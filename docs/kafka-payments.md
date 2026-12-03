# Kafka delivery for deferred mock payments

Apply all [database migrations](../README.md#postgresql-integration-checks) in a disposable database. Start a local Kafka broker, configure the Spring Boot datasource, and run:

```sh
SPRING_KAFKA_BOOTSTRAP_SERVERS=localhost:9092 \
ORDERS_KAFKA_PAYMENT_ENABLED=true \
mvn spring-boot:run
```

Use the [deferred order request](payment-outbox.md) and leave the direct database poller disabled for the Kafka demo. The API records `PENDING`, then the same request can replay the completed status. The application can create the demo topic if the broker permits it. Use authenticated broker access and restrict publish permissions to the relay outside the local demo.

```mermaid
sequenceDiagram
    participant DB as PostgreSQL
    participant Relay
    participant Kafka
    participant Consumer
    Relay->>DB: Lock one unpublished outbox row
    Relay->>Kafka: Send order UUID as key and value
    Kafka-->>Relay: Acknowledge
    Relay->>DB: Mark published and commit
    Kafka->>Consumer: Deliver payment command
    Consumer->>DB: Finalize once and commit
    Consumer-->>Kafka: Acknowledge by committing offset
```

The relay waits for a broker acknowledgment before it records publication. If the broker accepts the message and the relay exits before PostgreSQL commits, the row remains unpublished and a later send can duplicate the command. The consumer uses the order UUID to lock the outbox row and execute the stock change and completion mark in one transaction. A repeated command sees the completion mark and returns. PostgreSQL remains the authority for payment and stock state.

Spring Boot uses a record listener and commits the offset after the database call returns. A Node.js consumer would invoke the same database function with a bound UUID and advance the offset only after the database commit. The current relay holds its row lock while waiting for Kafka. A higher-throughput relay could use short claim transactions with expiring leases and fenced updates.

**Interview follow-up.** Would Kafka producer idempotence eliminate the duplicate between the broker acknowledgment and the PostgreSQL commit? It can deduplicate Kafka producer retries within a producer session. A replacement relay can still publish a second command after a database rollback.

## Retries and dead-letter recovery

The consumer retries processing failures twice with a one-second delay after the first attempt. Invalid UUID commands go directly to `portfolio.mock-payment-requested.v1-dlt`. The dead-letter record retains the original partition, key and value. Normal processing on that partition can resume after the broker acknowledges the dead-letter write.

If dead-letter publication fails, the recoverer throws and the source offset remains eligible for retry. If the broker accepts the dead-letter write and the consumer crashes before advancing the source offset, a repeated dead-letter record is possible. Use the original topic, partition and offset to correlate those records.

Dead-lettering does not decide whether payment succeeded or release the hold. Inspect the order and logs, repair the underlying fault, and replay the original order UUID through the payment topic using that UUID as the key. The same database guard prevents double processing. A Node.js consumer can follow the same sequence by awaiting the dead-letter send before committing the source offset. For this demo, replay is manual. External-provider reconciliation, alerts on dead-letter volume and oldest pending order age, and automatic retention are separate work.

**Interview follow-up.** Can the consumer commit the source offset as soon as it attempts to send to the dead-letter topic? It must first establish that Kafka accepted the dead-letter record. Otherwise a broker error could lose the only queued copy of a pending command.

Direct PostgreSQL polling remains an option for the mock workload when there is only one service and no need for Kafka consumers.
