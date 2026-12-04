# Monitor deferred payments

For the local demo, add `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,paymentqueue,metrics` to the [Kafka startup environment](kafka-payments.md). Keep these management endpoints on a restricted network in deployments.

| Endpoint | What it tells you |
| --- | --- |
| `GET /actuator/paymentqueue` | One PostgreSQL snapshot with `unpublished`, `awaitingOutcome` and `oldestAgeSeconds` |
| `GET /actuator/metrics/orders.payment.deadletter.published` | Acknowledged dead-letter publications since the Kafka consumer process started |

An empty queue reports zero. An unpublished row can indicate a slow relay or broker. A published row with no outcome can indicate consumer lag, a processing failure, or a dead-lettered command that needs operator attention. The oldest age includes both kinds of unfinished work. The same PostgreSQL snapshot can be queried from a Node.js worker deployment. Compare Kafka consumer lag, database errors, and the age of the oldest row before deciding where to investigate.

The dead-letter counter is available when the Kafka mode is enabled. It resets on process restart and can count repeat publications. Use the counter's rate across consumer instances, alongside broker offsets, to investigate spikes. The queue snapshot is shared across pods, so summing identical snapshots would multiply the same backlog by the replica count.

**Interview follow-up.** Why alert on age as well as depth? A queue with one stranded payment can stay small even while that order remains pending for hours. Age catches the stalled order. Depth helps identify sustained capacity pressure.
