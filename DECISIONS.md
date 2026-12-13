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