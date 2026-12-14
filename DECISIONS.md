# Architectural Decisions

## Task 1: GET /order/{id}

- A new `OrderNotFoundException` (RuntimeException) is thrown by `OrderService.getOrderById` when no order exists for the given ID.
- `GlobalExceptionHandler` (`@RestControllerAdvice`) maps `OrderNotFoundException` to HTTP 404 with body `{"message": "..."}`.
- `OrderRepository.findById` is overridden with `@EntityGraph(attributePaths = {"customer", "products"})` so the customer and products associations are eagerly loaded. This avoids `LazyInitializationException` with `spring.jpa.open-in-view: false` and prevents N+1 queries on the by-id read.

## Task 2: GET /customer?query=

- The whole `query` value is treated as a single case-insensitive substring of `customer.name` using `WHERE name ILIKE :pattern ESCAPE '\'` with the pattern wrapped as `%…%`.
- The query is not split into per-word AND conditions; a multi-word value like "John Doe" matches names containing the literal substring "John Doe" (case-insensitive).
- SQL LIKE wildcards (`\`, `%`, `_`) in the user-supplied `query` are escaped in the controller before binding, preventing wildcard injection and full-table enumeration.
- Blank or `null` `query` returns all customers (no filtering).
- Pagination (`Pageable`) is pushed to the database; no in-memory pagination is performed. The `pg_trgm` GIN index on `customer(name)` supports the `ILIKE '%…%'` search (created in `db.changelog-3.yaml`, rebuilt with the `gin_trgm_ops` operator class in `db.changelog-6.yaml`).
- The existing single-argument `getAllCustomers(Pageable)` is preserved as a delegate so existing service tests remain valid.

## Database / Liquibase changelogs

- `db.changelog-1.yaml` and `db.changelog-2.yaml` are the original changelogs (they apply `schema.sql` / `data.sql`) and are unchanged.
- `db.changelog-3.yaml` enables `pg_trgm`, adds an index on `"order"(customer_id)`, and creates a GIN index on `customer(name)`.
- `db.changelog-4.yaml` adds the `product` table and the `order_product` join table (see Task 4).
- `db.changelog-5.yaml` synchronises the `customer_id_seq`, `order_id_seq`, and `product_id_seq` sequences with `setval(...)` after the seed data.
- `db.changelog-6.yaml` drops and recreates `idx_customer_name_gin_trgm` with the explicit `gin_trgm_ops` operator class (a plain Liquibase GIN index does not use the trigram operator class).
- `db.changelog-7.yaml` seeds five demo products and links them to the seed orders via `order_product`.

## Task 3: high-latency performance & architecture refactor

- Introduced a **service layer** (`CustomerService`, `OrderService`, `ProductService`) with MapStruct mappers and request/response DTOs. Controllers no longer call repositories directly, and JPA entities are not exposed in request/response bodies.
- Replaced Lombok `@Data` on the `Customer` and `Order` entities with `@Getter`/`@Setter`. `@Data`-generated `equals()`/`hashCode()`/`toString()` recurse across the bidirectional `Customer ↔ Order` association, causing `StackOverflowError` and accidental lazy loading whenever a record is logged or compared.
- Set `spring.jpa.open-in-view: false` so the Hibernate `Session` is closed before JSON serialisation, trading the hidden lazy-query N+1 of OSIV for explicit, batched loading.
- Set `spring.jpa.hibernate.properties.default_batch_fetch_size: 50` (plus `@BatchSize(50)` on the collections) so lazy collections load in fixed-size batches rather than one query per parent row.
- Set `spring.jpa.hibernate.ddl-auto: validate` (Liquibase owns the schema; Hibernate does not create or modify it).
- Adopted a mixed entity-graph strategy to keep pagination in the database:
  - `@EntityGraph` fetches the `@ManyToOne` side on **paged** queries (`OrderRepository.findAll` fetches `customer`).
  - Collection `@EntityGraph`s are **not** combined with `Pageable`: a collection fetch join with `Pageable` triggers Hibernate `HHH90003004` and forces in-memory pagination. Those collections are loaded in batches via `default_batch_fetch_size`/`@BatchSize` instead.
  - By-id reads may eagerly join collections: `OrderRepository.findById` fetches `customer` + `products`; `ProductRepository.findById` fetches `orders`.
- Added pagination (`Pageable`) to the list endpoints and an allowlist of sortable properties (`customer`: `id`, `name`; `order`/`product`: `id`, `description`); an unknown sort property is rejected with HTTP 400.

## API resource naming

- Collections are exposed under a plural, canonical path (`/customers`, `/orders`, `/products`).
- The singular form (`/customer`, `/order`, `/product`) is also accepted as an alias and resolves to the same handlers, so clients using the original singular paths keep working.
- Canonical forms are what clients and documentation (`OpenAPI.yaml`, `README.md`) should reference.

## Task 4: Products Domain & Order-Product Relationship

- A `product` table (`id BIGSERIAL PRIMARY KEY`, `description VARCHAR(255) NOT NULL`) and an `order_product` join table (`order_id`, `product_id`) are created in `db.changelog-4.yaml`. Foreign keys reference `order(id)` and `product(id)`; indexes exist on both `order_id` and `product_id` columns.
- The `Order` entity has a `@ManyToMany` relationship to `Product` via the `order_product` join table, with `@BatchSize(50)` to avoid N+1 when loading order products. The `Product` entity maps `orders` via `mappedBy = "products"` with `@BatchSize(50)`.
- Existing seed data in `data.sql` is unaffected: no NOT NULL column was added to `order`. `db.changelog-7.yaml` then links each seed order to at least one product, so seed orders no longer return an empty products list.
- `OrderDTO` includes `List<OrderProductDTO> products` (truncated product representation). `ProductDTO` includes `List<Long> orderIds` (order IDs containing that product).
- `OrderRepository.findAll` fetches only the `@ManyToOne` `customer` via `@EntityGraph(attributePaths = {"customer"})`, with the `products` collection loaded in batches. `OrderRepository.findById` fetches `customer` + `products`. `ProductRepository.findAll` uses no `@EntityGraph` (batch fetching only), while `ProductRepository.findById` fetches `orders` via `@EntityGraph(attributePaths = {"orders"})`.
- `POST /order` requires 1 or more valid product IDs. An empty or null `productIds` list returns HTTP 400 (`IllegalArgumentException` → `GlobalExceptionHandler`). Any non-existent product ID also returns HTTP 400.
- `ProductNotFoundException` (RuntimeException) is thrown by `ProductService.getProductById` when no product exists; mapped to HTTP 404 by `GlobalExceptionHandler`.
- `IllegalArgumentException` is globally mapped to HTTP 400 by `GlobalExceptionHandler`, covering both invalid product IDs on order creation and invalid sort properties.

## Testing: embedded PostgreSQL

- DB-backed tests (`CustomerRepositoryTest`, `ProductRepositoryTest`, `CustomerServiceTest`, `OrderServiceTest`, `ProductServiceTest`) no longer require an externally running PostgreSQL instance on `localhost:5433`.
- They use Zonky's embedded PostgreSQL via `@AutoConfigureEmbeddedDatabase(type = POSTGRES, provider = EMBEDDED)` (dependency `io.zonky.test:embedded-database-spring-test` + `io.zonky.test:embedded-postgres`).
- This runs a real PostgreSQL server self-contained (no Docker, no manual instance), so `pg_trgm`, GIN indexes, `ILIKE ESCAPE`, `BIGSERIAL`, `setval`, and native SQL are all exercised against a true PostgreSQL during `./gradlew test` / `check`.
- Liquibase migrations run against the embedded database on test context startup, preserving the "PostgreSQL-backed integration test" intent of the previous `@DataJpaTest(replace = NONE)` approach.
- The `Dockerfile` build stage no longer installs PostgreSQL; it runs `./gradlew check` (which self-provisions the embedded database) as a non-root user.