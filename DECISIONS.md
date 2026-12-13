# Architectural Decisions

## Task 1: GET /order/{id}

- A new `OrderNotFoundException` (RuntimeException) is thrown by `OrderService.getOrderById` when no order exists for the given ID.
- `GlobalExceptionHandler` (`@RestControllerAdvice`) maps `OrderNotFoundException` to HTTP 404 with body `{"message": "..."}`.
- `OrderRepository.findById` is overridden with `@EntityGraph(attributePaths = {"customer"})` so the customer association is eagerly loaded. This avoids `LazyInitializationException` with `spring.jpa.open-in-view: false` and prevents N+1 queries.

## Task 2: GET /customer?query=

- The whole `query` value is treated as a single case-insensitive substring of `customer.name` using `WHERE name ILIKE :pattern ESCAPE '\\'` with the pattern wrapped as `%…%`.
- The query is not split into per-word AND conditions; a multi-word value like "John Doe" matches names containing the literal substring "John Doe" (case-insensitive).
- SQL LIKE wildcards (`\`, `%`, `_`) in the user-supplied `query` are escaped in the controller before binding, preventing wildcard injection and full-table enumeration.
- Blank or `null` `query` returns all customers (no filtering).
- Pagination (`Pageable`) is pushed to the database; no in-memory pagination is performed. The existing `pg_trgm` GIN index on `customer(name)` (added in `db.changelog-3.yaml`) supports the `ILIKE '%…%'` search.
- The existing single-argument `getAllCustomers(Pageable)` is preserved as a delegate so existing service tests remain valid.

## Database

- No new Liquibase changelog was created for Tasks 1 and 2. The required indexes (`"order"(customer_id)` and `customer(name)` GIN with `pg_trgm`) already exist in `db.changelog-3.yaml`.

## API resource naming

- Collections are exposed under a plural, canonical path (`/customers`, `/orders`, `/products`).
- The singular form (`/customer`, `/order`, `/product`) is also accepted as an alias and resolves to the same handlers, so clients using the original singular paths keep working.
- Canonical forms are what clients and documentation (`OpenAPI.yaml`, `README.md`) should reference.

## Task 4: Products Domain & Order-Product Relationship

- A `product` table (`id BIGSERIAL PRIMARY KEY`, `description VARCHAR(255) NOT NULL`) and an `order_product` join table (`order_id`, `product_id`) are created in `db.changelog-4.yaml`. Foreign keys reference `order(id)` and `product(id)`; indexes exist on both `order_id` and `product_id` columns.
- The `Order` entity has a `@ManyToMany` relationship to `Product` via the `order_product` join table, with `@BatchSize(50)` to avoid N+1 when loading order products. The `Product` entity maps `orders` via `mappedBy = "products"` with `@BatchSize(50)`.
- Existing seed data in `data.sql` is unaffected: no NOT NULL column was added to `order`, so existing seed orders simply return an empty products list.
- `OrderDTO` includes `List<OrderProductDTO> products` (truncated product representation). `ProductDTO` includes `List<Long> orderIds` (order IDs containing that product).
- `OrderRepository.findAll` and `findById` use `@EntityGraph(attributePaths = {"customer", "products"})` to eagerly load products and avoid N+1. `ProductRepository.findAll` and `findById` use `@EntityGraph(attributePaths = {"orders"})` to eagerly load orders for `orderIds`.
- `POST /order` requires 1 or more valid product IDs. An empty or null `productIds` list returns HTTP 400 (`IllegalArgumentException` → `GlobalExceptionHandler`). Any non-existent product ID also returns HTTP 400.
- `ProductNotFoundException` (RuntimeException) is thrown by `ProductService.getProductById` when no product exists; mapped to HTTP 404 by `GlobalExceptionHandler`.
- `IllegalArgumentException` is globally mapped to HTTP 400 by `GlobalExceptionHandler`, covering both invalid product IDs on order creation and invalid sort properties.
- No new Liquibase changelog was needed for Tasks 1–3 beyond `db.changelog-4.yaml` for Task 4.

## Testing: embedded PostgreSQL

- DB-backed tests (`CustomerRepositoryTest`, `ProductRepositoryTest`, `CustomerServiceTest`, `OrderServiceTest`, `ProductServiceTest`) no longer require an externally running PostgreSQL instance on `localhost:5433`.
- They use Zonky's embedded PostgreSQL via `@AutoConfigureEmbeddedDatabase(type = POSTGRES, provider = EMBEDDED)` (dependency `io.zonky.test:embedded-database-spring-test` + `io.zonky.test:embedded-postgres`).
- This runs a real PostgreSQL server self-contained (no Docker, no manual instance), so `pg_trgm`, GIN indexes, `ILIKE ESCAPE`, `BIGSERIAL`, `setval`, and native SQL are all exercised against a true PostgreSQL during `./gradlew test` / `check`.
- Liquibase migrations run against the embedded database on test context startup, preserving the "PostgreSQL-backed integration test" intent of the previous `@DataJpaTest(replace = NONE)` approach.
- The `Dockerfile` build stage no longer installs PostgreSQL; it runs `./gradlew check` (which self-provisions the embedded database) as a non-root user.