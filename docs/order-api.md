# Place an order with a mock payment

Use the same local setup as the [inventory reservation API](reservation-api.md). Start with a disposable database and insert a fresh SKU with one available unit.

```sql
INSERT INTO inventory VALUES ('order-demo', 1);
```

```sh
curl -i http://localhost:8080/orders \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 2a07ad98-ebad-4a76-966c-c8327b9e2bc9' \
  -d '{"sku":"order-demo","quantity":1,"mockPaymentApproved":false}'
```

A processed request returns HTTP 200 with `orderId` and `status`. Invalid inputs return 400. Reusing an order ID with a different payload returns 409. The order ID is also the request's idempotency key for this endpoint.

| Status | Committed result |
| --- | --- |
| CONFIRMED | Payment simulation approved and the stock was deducted. |
| OUT_OF_STOCK | SKU missing or insufficient stock. Payment simulation was skipped. |
| PAYMENT_DECLINED | Payment simulation declined and stock was restored. |

## Transaction boundary

Spring Boot invokes one PostgreSQL function in a Read Committed transaction. A Node.js service could use the same function with bound parameters and the same isolation level. The function claims the order ID, conditionally deducts stock, applies the mock payment decision, and records the outcome before commit. An exact retry reads the stored result. If a decline releases the last unit, a waiting transaction can acquire that unit after the first commits. If the process dies before commit, the order and stock changes roll back together.

The boolean payment input is a local demo control. A real payment provider requires a trusted server-side payment command and an external idempotency key. Use a durable order status and commit an outbox record with the reservation. The worker can call the provider outside the database transaction and reconcile an unknown response before releasing inventory.

**Interview follow-up.** Why can't a duplicate decline release stock twice? Only the caller that creates the order executes the stock updates. The next caller waits on the order ID and reads the committed outcome.
