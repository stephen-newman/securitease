# Solution outline

Coding was done using IntelliJ Community Edition with the Cline agentic coding tool, set up to use the free LLM cline-free/nemotron-3.5-super-vl

This document records the source-level changes applied to the original Store
application, to implement the requirements documented in README.md.
It was initially derived from the git history and the source diffs.


## Commit map

| Commit | Phase |
| --- | --- |
| `a2c1910` | Initial commit |
| `1ee1ba7` | Developer tooling — Spotless format, JaCoCo coverage gate, `.clinerules`/`.clineignore` |
| `d7938f1` | Task 3 — high-latency performance & architecture refactor |
| `71f66ef` | Task 1 (`GET /order/{id}`) + Task 2 (`GET /customer?query=`) |
| `f405018` | Task 4 — products domain & order-product relationship |
| `357e12f` | Phase 3 — CI pipeline, Docker & `DECISIONS.md` |
| `8e3b8a2` / `65f78fc` | Tests refactored to embedded PostgreSQL (Zonky) |
| `7827ce6` / `feebba9` | Bonus — CI builds & pushes a Dockerized image |
| `eb0a531` | Review fixes — pg_trgm raw SQL, entity-graph cleanup, sort allowlists, OpenAPI |
| `d72201f` | API consistency — plural canonical + singular aliases |

# Commits

## 1. Developer tooling & code quality

Set up developer tooling and assessed the quality of the initial code base.

- `build.gradle` tooling:
  - **Spotless** (`com.diffplug.spotless` 6.25.0) enforcing **Palantir Java Format**
    (2.103.0, `PALANTIR` style, Javadoc formatting), a strict import order
    (`com`, `jakarta`, `lombok`, `org`, blank, `javax|java`, `#`), unused-import
    removal, and annotation formatting.
  - **JaCoCo** with `jacocoTestCoverageVerification`: an 80% line-coverage gate,
    excluding mapper/dto/entity classes and `StoreApplication`. `check` depends on it.
  - `bootJar` is packaged as `app.jar`.
- `.clinerules` and `.clineignore` added for efficient agent/development workflow.

## 2. Task 3 — high-latency performance & architecture refactor

The context is a __high-latency link between the app and the database__ — so every extra query round trip is the dominant cost. The original code multiplied round trips in several ways and did full table work on every request.

Users have complained that in production the GET endpoints can get very slow. The database is unfortunately not co-located with the application server, and there's high latency between the two. Identify if there are any optimisations that can improve performance.

### Performance Issues

1. Lombok `@Data` on bidirectional `@Entity` classes
- `Customer` (`@OneToMany(mappedBy="customer") List<Order> orders`) and `Order` (`@ManyToOne Customer customer`) were both annotated `@Data`.
- `@Data` generates `toString()`/`equals()`/`hashCode()` over __all__ fields. With a bidirectional association, `Customer.toString()` → iterates `orders` → `Order.toString()` → references `customer` → __infinite recursion (`StackOverflowError`)__ and accidental lazy-loading of collections any time a record is logged/compared.

2. Open Session In View left on (`spring.jpa.open-in-view` unset = default `true`)
- With OSIV enabled, the Hibernate `Session` stays open through controller mapping and JSON serialization. Lazy associations touched during serialization each trigger a SQL query, and there is no transaction boundary or batching discipline around that — a hidden N+1.

3. N+1 queries from lazy associations during DTO mapping
- Controllers called `customerMapper.customersToCustomerDTOs(customerRepository.findAll())` and `orderMapper...`.
- `CustomerDTO.orders` and `OrderDTO.customer` forced the generated mapper to call `customer.getOrders()` / `order.getCustomer()` per row → __one extra query per entity__, issued over the slow link.

4. No pagination — full-table load on every `GET`
- `GET /customer` and `GET /order` used `repository.findAll()` (no `Pageable`) and serialized the __entire table__ each call (all rows transferred over the high-latency link, plus the per-row lazy queries above).

5. Missing database indexes
- `db.changelog-1.yaml`/`-2.yaml` only ran `schema.sql`/`data.sql`; there was __no index on `order(customer_id)`__ (so every "orders for customer X" lookup was a full `order` scan) and __no trigram index on `customer(name)`__ (substring search would be a full table scan).

6. Minor: small batch size + SQL logging
- `default_batch_fetch_size: 10` limited lazy-load batching, and `format_sql: true` (with `use_sql_comments: true`) added per-query formatting overhead — noise, not the main cost.

### Fixes Made

Refactored the application to introduce a proper Service layer and fix high-latency database bottlenecks

1. Replace Lombok `@Data` on `Customer` and `Order` entities with `@Getter` and `@Setter`.
2. Add a new Liquibase changelog (`db.changelog-3.yaml`, registered in `db.changelog-master.yaml`) to add an index on `"order"(customer_id)` and enable `pg_trgm` with a GIN index on `customer(name)` for substring search.
3. Eliminate N+1 queries on `Customer` and `Order` retrieval (using `@EntityGraph` for the `@ManyToOne` side and `default_batch_fetch_size: 50` for collections), and set `spring.jpa.open-in-view: false` in `application.yaml`. The related Hibernate `HHH90003004` collection-fetch/pagination issue was fixed later — see §10.
4. Add pagination (`Pageable`) to `GET /customer` and `GET /order`, and use clean Request/Response DTOs instead of exposing JPA entities in `@RequestBody`. Sort property allowlisting (`id`, `name`, `description`) was added later — see §10.
5. Update `CustomerControllerTests` and `OrderControllerTests` for the new Service layer.



- `application.yaml`:
  - `spring.jpa.open-in-view: false`
  - `spring.jpa.properties.hibernate.default_batch_fetch_size: 50`
  - `spring.jpa.hibernate.ddl-auto: validate`
- New Liquibase changelog `db.changelog-3.yaml`:
  - `CREATE EXTENSION IF NOT EXISTS pg_trgm`
  - index `idx_order_customer_id` on `order(customer_id)`
  - GIN index `idx_customer_name_gin_trgm` on `customer(name)` for substring search
- Introduced a **service layer** (`CustomerService`), MapStruct mappers, and
  request/response DTOs that use truncated representations to break the circular
  Customer ↔ Order relationship. Entities use `@Getter`/`@Setter` (never `@Data`).

### Other Fixes Not Implemented

- __Add `@Cacheable` for the by-id reads__ (`getOrderById`, `getProductById`) with Caffeine (TTL + `maximumSize`) and `@CacheEvict` on the corresponding create methods. Highest hit rate, cleanest invalidation.

- __Leave list endpoints uncached__ (or use a short TTL + normalized key, or better, HTTP `ETag`/`Cache-Control`).

- __Skip column-level projections__ unless profiling shows query result bandwidth/network is a measured bottleneck — the schema is too small for it to matter now. If you *did* need it later, use interface projections (`Page<CustomerSummary>`) for the list endpoints.

## 3. Task 1 — `GET /order/{id}`

### Changes made

Extend the order endpoint to find a specific order, by ID

- `OrderService.getOrderById` returns an `OrderDTO` or throws `OrderNotFoundException`.
- `OrderRepository.findById` is overridden with `@EntityGraph(attributePaths = {"customer"})`
  (later `{"customer", "products"}`) to avoid `LazyInitializationException` under
  `open-in-view: false` and prevent N+1 queries.
- `GlobalExceptionHandler` (`@RestControllerAdvice`) maps `OrderNotFoundException`
  to HTTP 404 with body `{"message": …}`.

## 4. Task 2 — `GET /customer?query=`

Extend the customer endpoint to find customers based on a query string to match a substring of one of the words in their name

### Changes made

- `CustomerRepository.findByNameIlike` adds a native query:
  `SELECT * FROM customer WHERE name ILIKE :pattern ESCAPE '\'` — a single,
  case-insensitive substring match.
- The controller escapes SQL `LIKE` wildcards (`\`, `%`, `_`) before binding to
  prevent wildcard injection / full-table enumeration; a blank or `null` `query`
  returns all customers.
- Pagination (`Pageable`) is kept in the database; the `pg_trgm` GIN index
  supports the `ILIKE '%…%'` search.

## 5. Task 4 — products domain & order-product relationship

Add a new endpoint /products to model products which appear in an order:
* A single order contains 1 or more products.
* A product has an ID and a description.
* Add a POST endpoint to create a product
* Add a GET endpoint to return all products, and a specific product by ID
* In both cases, also return a list of the order IDs which contain those products
* Change the orders endpoint to return a list of products contained in the order

- Liquibase `db.changelog-4.yaml`: `product` table (`id BIGSERIAL`,
  `description VARCHAR(255) NOT NULL`) and `order_product` join table
  (`order_id`, `product_id`) with composite primary key, foreign keys to
  `order`/`product`, and indexes on both columns.
- Liquibase `db.changelog-5.yaml`: `setval(...)` sequence synchronisation for
  `customer_id_seq`, `order_id_seq`, and `product_id_seq`.
- New `Product` entity (many-to-many with `Order`), `ProductDTO`,
  `OrderProductDTO`, `ProductMapper`, `ProductService`, `ProductController`.
- `OrderDTO` gains `List<OrderProductDTO> products`; `ProductDTO` includes
  `List<Long> orderIds`.
- `POST /order` requires one or more valid product ids (empty/null or unknown ids
  → HTTP 400); `ProductNotFoundException` → HTTP 404.

## 6. Database / Liquibase summary

- `db.changelog-1.yaml` and `db.changelog-2.yaml` (the original changelogs that
  reference `schema.sql` / `data.sql`) are unchanged.
- `db.changelog-3.yaml` … `db.changelog-6.yaml` were added, and all six changelogs
  are registered in `db.changelog-master.yaml`.

## 7. Refactor Testing — use an embedded PostgreSQL

The added repository and service tests initially ran against an externally-running PostgreSQL (Docker or `localhost:5433`); they now use an embedded PostgreSQL instead.

### Changes made

- Replaced the external `localhost:5433` database requirement with **Zonky
  embedded PostgreSQL** (`io.zonky.test:embedded-database-spring-test:2.8.0`,
  `io.zonky.test:embedded-postgres:2.2.3`, plus
  `embedded-postgres-binaries-linux-arm64v8:14.25.0` for Apple-Silicon/arm64 builds).
- Added PostgreSQL-backed tests: `CustomerRepositoryTest`, `ProductRepositoryTest`,
  and service tests `CustomerServiceTest`, `OrderServiceTest`, `ProductServiceTest`.
- Controller tests (`@WebMvcTest` with mocked services) cover `CustomerController`,
  `OrderController`, and `ProductController` — including the alias and
  invalid-sort cases.
- Liquibase migrations run against the embedded database on test context startup.

## 8. CI, Docker & supply-chain (Phase 3 + Bonus)

Bonus points: 
Implement a CI pipeline on the platform of your choice to build the project and deliver it as a Dockerized image

- Add JaCoCo exclusion rules for generated code, DTOs, or config classes.
- Add a separate Liquibase validation step (e.g., liquibase:validate)
- Add a Trivy filesystem scan of the repository for vulnerable dependencies
- Configure a .trivyignore.yaml template for excluding test fixtures
- Add a non-root user to your Dockerfile (least privilege, and required for the embedded-PostgreSQL build step)
- enable Docker layer caching in GitHub Actions so the push step reuses the scanned layers without rebuilding
- Optimize your Dockerfile layer order so Gradle dependencies are cached separately from your source code
- Add a starter docker-compose.yml for running the Spring Boot container alongside PostgreSQL locally

### Changes made
- `Dockerfile`: two-stage build — an `eclipse-temurin:17-jdk-jammy` builder runs
  `./gradlew check` + `bootJar` as a non-root user, and a minimal
  `eclipse-temurin:17-jre-jammy` runtime runs `app.jar`.
- `docker-compose.yml`: the application plus a `postgres:16.2` service.
- `.github/workflows/ci.yml` (6 jobs): `lint-and-format` (spotlessCheck),
  `test-and-coverage` (tests + JaCoCo report + 80% verification),
  `liquibase-validate`, `trivy-filesystem-scan`, `build-and-push` (GHCR via
  buildx), and `trivy-image-scan`.
- `qodana.yaml` (with a suppression for the `VulnerableLibrariesLocal` finding on
  `npm:@faker-js/faker:7.6.0` / CVE-2026-73231 under `utils/**`), `trivy.yaml`,
  `.trivyignore.yaml`, and `.dockerignore`.


### Further CI Checks (Not Implemented)

| Type | Tool | Notes |
| --- | --- | --- |
| SAST | GitHub CodeQL (`github/codeql-action`) | Native to GitHub Actions; understands Spring Boot annotations/data flows and uploads findings to the Security tab. |
| SAST (bytecode) | SpotBugs + FindSecBugs | Runs inside Gradle/Maven during build; catches Java-specific flaws (weak crypto, XXE, SQLi, Spring Security misconfigs). |
| SCA (dependencies) | OWASP Dependency-Check or Trivy (fs) | Scans the Gradle/Maven dependency tree against NVD/OSV for vulnerable transitive jars. |


## 9. Security hardening

To maximise application security

### 1. Dependency / CVE remediation (`build.gradle`)

- __PostgreSQL JDBC pinned to `42.7.15`__ (overriding Spring Boot's managed version) — fixes CVE-2025-49146 and CVE-2026-134841 through CVE-2026-134848 (and others).
- __Apache Commons Codec pinned to `1.23.0`__ — fixes CVE-2026-119078 and CVE-2026-124077 (`commons-codec < 1.23.0`).

### 2. SQL injection & input-handling protections (application code)

- __Parameterized queries only.__ No user input is concatenated into JPQL/HQL/native SQL. Example: the customer search uses a bound parameter, `CustomerRepository.findByNameIlike` → `... WHERE name ILIKE :pattern ESCAPE '\'`.
- __`LIKE` wildcard escaping.__ On `GET /customer?query=`, the controller escapes `\`, `%`, and `_` before binding, preventing wildcard injection (where an attacker could turn a search into a full-table enumeration or regex-like match).
- __Sort-property allowlisting.__ Public GET endpoints validate/allowlist the `Pageable` sort fields (`id`, `name`, `description`); unknown properties → 400. Defense-in-depth so arbitrary/undocumented columns can't be probed via sorting.

### 3. Information disclosure / exception handling

- `GlobalExceptionHandler` (`@RestControllerAdvice`) returns a minimal `{"message": "..."}` body for `OrderNotFoundException`/`ProductNotFoundException` (404) and `IllegalArgumentException` (400) — no stack traces or internal details leak to clients.

### 4. Supply-chain & vulnerability scanning in CI (`.github/workflows/ci.yml`)

- __Trivy filesystem scan__ and __Trivy container-image scan__ jobs in the pipeline.
- __Pinned GitHub Actions to full commit SHAs__ (e.g. `aquasecurity/setup-trivy@e07451d…`, `aquasecurity/trivy-action@475ab18…`) — pinned for supply-chain safety rather than mutable tags.
- __Liquibase `validate`__ job verifies the changelog against a real PostgreSQL before builds are allowed through.

### 5. Trivy policy files

- __`trivy.yaml`__: fail the build (`exit-code: 1`) only on __CRITICAL/HIGH__; `ignore-unfixed: true` (don't fail on vulns with no fix available yet); scans OS + library packages.
- __`.trivyignore.yaml`__: scoped waiver for __CVE-2026-73231__ limited to `utils/package-lock.json`, with a justification (Faker is used only for local fake seed-data generation; its `helpers.fake` path never receives untrusted input).

### 6. Container & image hardening

- __Multi-stage build__ → ships a __minimal JRE image__ (`eclipse-temurin:17-jre-jammy`); the JDK/build toolchain is not present at runtime, reducing the attack surface.
- __Non-root users__ in both stages (`builduser` in the builder, `appuser` in the runtime) — least privilege.
- __`.dockerignore`__ slims the build context, excluding `.git`, logs, IDE files, and local-only docs — reducing the chance of leaking credentials/config into the image.
- __Container-aware JVM flags__ (`-XX:+UseContainerSupport`, `-XX:MaxRAMPercentage=75.0`) bound memory usage.

__Notably out of scope (unchanged):__ the REST API still has no authentication/authorization layer and relies on the surrounding deployment (TLS at the ingress/proxy) for transport security — that's a pre-existing condition, not something hardened in this pass.



## 10. Review fixes (`eb0a531`)

Reviewed the implementation looking for improvements

### Fixes Made

- `db.changelog-6.yaml`: drop and recreate `idx_customer_name_gin_trgm` via
  **raw SQL** with the explicit `gin_trgm_ops` operator class (the earlier
  Liquibase-style GIN index did not use the trigram operator class).
- Removed collection `@EntityGraph`s from paged `findAll` queries —
  `OrderRepository.findAll` keeps only the `@ManyToOne` `customer` graph and
  `ProductRepository.findAll` keeps none — avoiding Hibernate `HHH90003004` /
  in-memory pagination.
- Added sort allowlists on the public GET endpoints (`id`, `name`, `description`
  as applicable); an invalid sort property → HTTP 400 via `IllegalArgumentException`.
- `OpenAPI.yaml` rewritten to match the implementation (plural canonical paths
  plus an alias note).

## 11. API consistency (`d72201f`)

Collections of Customers and Orders were exposed in the API using singular form while Products was exposed using the plural form. To be internally consistent aliases were added so that both singular and plural forms are available for all collections.

### Fixes Made

- Controllers now accept both plural (canonical) and singular alias paths via
  `@RequestMapping` arrays:
  - `CustomerController`: `{"/customers", "/customer"}`
  - `OrderController`: `{"/orders", "/order"}`
  - `ProductController`: `{"/products", "/product"}`
- Added alias regression tests and updated `OpenAPI.yaml` paths to the canonical
  forms (`/customers`, `/orders`, `/orders/{id}`, `/products`, `/products/{id}`).

