# Deferred payment with a transactional outbox

Apply all migrations using the [database setup](../README.md#postgresql-integration-checks) and configure the [Spring Boot datasource](reservation-api.md). Insert one available unit for `async-demo` in the disposable database.

```sh
mvn spring-boot:run -Dspring-boot.run.arguments=--orders.mock-payment-worker.enabled=true
```

```sh
curl -s http://localhost:8080/orders/async \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 2cdee06a-6461-4d59-a3c3-da4cb51142c9' \
  -d '{"sku":"async-demo","quantity":1,"mockPaymentApproved":false}'
```

The first response is HTTP 200 with `PENDING` when stock was reserved. Repeating the same request returns the current status. After the worker commits, a replay of this decline returns `PAYMENT_DECLINED`, and stock is available again. An order with insufficient stock returns `OUT_OF_STOCK` without creating a payment command. Reusing the UUID with different inputs or across the synchronous and deferred endpoints returns HTTP 409.

```mermaid
sequenceDiagram
    participant API as Spring Boot API
    participant DB as PostgreSQL
    participant Worker as Mock worker
    API->>DB: Reserve stock and insert pending order and outbox row
    DB-->>API: Commit
    Worker->>DB: Claim next unlocked pending outbox row
    Worker->>DB: Finalize order and mark outbox processed
    DB-->>Worker: Commit
```

Order creation commits the stock deduction and payment command together. A worker uses a row lock with `SKIP LOCKED`, so another worker can process a different row. The mock payment is deterministic and has no external side effect. Processing, stock restoration on decline, and marking the row processed share one database transaction. A worker crash before commit rolls back all three and releases the lock.

**Interview follow-up.** Why is the same lock insufficient for a real provider call? A provider may accept the charge even if the database transaction rolls back. A later attempt must reuse the provider's idempotency key, and an ambiguous response needs reconciliation. A Spring Boot or Node.js relay can publish an order-keyed Kafka command after the order commits. Mark delivery only after acknowledgment, and design the consumer to accept duplicate delivery. The [Kafka relay](kafka-payments.md) runs the same mock decision through a broker.
