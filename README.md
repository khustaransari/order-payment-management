# Order and payment management

Two orders arrive for the last unit of a SKU. The first component of this Java backend project defines when a reservation succeeds and tests that exactly one order gets the unit.

## Run the full stack locally

With Docker and Compose installed, run `docker compose up --build --wait`, then run `python3 tests/smoke_compose.py` from the repository root. The smoke test submits a declined payment, verifies the restored unit can be sold, then checks that the next order is out of stock.

See the [Compose guide](docs/compose-demo.md) for ports, initialization, and shutdown.

## Run the checks

With JDK 21 installed, run `sh check.sh`. It compiles with warnings treated as errors, exercises invalid quantities and insufficient stock, then runs 100 two-thread races. It requires no external dependencies.

## PostgreSQL integration checks

Point the standard PostgreSQL client environment variables at a fresh, disposable PostgreSQL 16 database. The test suites truncate the inventory, reservation, order, and outbox tables in the disposable database.

```sh
psql -X -v ON_ERROR_STOP=1 -f db/001_inventory.sql
psql -X -v ON_ERROR_STOP=1 -f db/002_orders.sql
psql -X -v ON_ERROR_STOP=1 -f db/003_payment_outbox.sql
psql -X -v ON_ERROR_STOP=1 -f db/004_kafka_payment_relay.sql
python3 tests/test_inventory_postgres.py
```

`reserve_inventory(reservation_id, sku, quantity)` returns true when stock is reserved and false when stock is insufficient or the SKU is unknown. Retrying the same inputs returns the recorded outcome, including rejections. A new purchase attempt uses a new UUID.

See the [reservation API guide](docs/reservation-api.md) for the Spring Boot setup and HTTP contract.

## Implementation roadmap

- [x] Implement the reservation contract for a shared inventory object.
- [x] Persist inventory and reservation IDs in PostgreSQL. Exercise concurrent reservations with independent database connections.
- [x] Add a Spring Boot endpoint and replay a reservation after a lost response.
- [x] Place an order and release stock after a mock payment decline. See the [order API and design](docs/order-api.md).
- [x] Queue payment work with a [transactional outbox](docs/payment-outbox.md) and restore stock after a deferred mock decline.
- [x] Relay payment commands to Kafka and handle duplicates. See the [Kafka payment guide](docs/kafka-payments.md).
- [x] Bound Kafka retries and route exhausted commands to a dead-letter topic.
- [x] Expose [payment queue and dead-letter metrics](docs/payment-monitoring.md).
- [ ] Reconcile external payment outcomes.

See the [inventory design](docs/inventory.md) for concurrency guarantees and interview questions.
