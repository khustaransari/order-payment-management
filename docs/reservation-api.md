# Inventory reservation API

Run this local demo with JDK 21, Maven, and a disposable PostgreSQL 16 database initialized with `db/001_inventory.sql` followed by `db/002_orders.sql`, `db/003_payment_outbox.sql`, and `db/004_kafka_payment_relay.sql`. Set `SPRING_DATASOURCE_URL` to the JDBC URL for that database and supply `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD` through the environment. Integration tests replace the contents of the inventory, order, and outbox tables.

```sh
mvn verify
mvn spring-boot:run
```

Add a sample row with `INSERT INTO inventory VALUES ('demo-sku', 1);` before the request. Use a new UUID for each logical reservation and repeat the same UUID and body if the response is lost.

```sh
curl -i http://localhost:8080/inventory/reservations \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 71086e57-cde3-4997-a1a8-0c0929dce245' \
  -d '{"sku":"demo-sku","quantity":1}'
```

| Outcome | HTTP response |
| --- | --- |
| Accepted reservation or exact replay of one | 200 with reservationId and accepted true |
| Insufficient stock, unknown SKU, or replay of a recorded rejection | 200 with reservationId and accepted false |
| Missing or invalid UUID, blank SKU, or invalid quantity | 400 |
| Valid request reusing a UUID with different inputs | 409 |

Spring validates the payload and invokes the PostgreSQL function with bound parameters in a Read Committed transaction. The response is serialized after the transaction commits. A retry can safely reach a different pod. A Node.js adapter can use the same contract with a bound `SELECT reserve_inventory($1, $2, $3)` on its PostgreSQL connection.

**Interview follow-up.** What if stock is replenished after a rejection? An exact replay returns the recorded rejection. A new purchase attempt uses a fresh UUID. This local demo has no authentication or tenant scoping. A deployed API should scope the idempotency key to the authenticated tenant or caller.

See the [database concurrency notes](inventory.md) for the lock and rollback behavior.
