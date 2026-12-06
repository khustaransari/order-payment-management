# Portfolio coverage

| Workstream | Current milestone | Next milestones |
| --- | --- | --- |
| Orders and payments | Inventory concurrency, PostgreSQL receipts, Spring Boot APIs, mock payment with stock release, transactional payment outbox, Kafka delivery, bounded retries, dead-letter topic, queue monitoring, and Docker Compose | External payment saga and compensation, Redis concurrency where warranted |
| [Collaborative whiteboard](https://github.com/khustaransari/collaborative-whiteboard) | React/TypeScript canvas, versioned WebSocket snapshots and reconnect | Room isolation, cursor and drag updates, reconnect, conflict resolution, PostgreSQL history, Redis fan-out, auth |
| Distributed job scheduler | Planned | PostgreSQL job leases, Node workers, backoff, failure recovery and DLQ, Redis where justified, React dashboard, Docker |
| Design collection | Inventory concurrency notes | Implement and test the remaining LLDs and publish the HLD case studies with explicit assumptions |

## Low-level designs

- [x] Inventory reservation concurrency
- [ ] Splitwise, parking lot, elevators, movie tickets, concurrent booking
- [ ] Distributed rate limiting, notifications, payments, task scheduler
- [ ] LRU/LFU caches, logging, pub/sub, in-memory database

## High-level designs

- [ ] E-commerce orders, payment gateway, distributed notifications
- [ ] Messaging, video streaming, ride booking
- [ ] Scheduler, real-time leaderboard, collaborative canvas
- [ ] Candidate export and ATS integration, distributed auth, API gateway and rate limiting
