# Order and payment management

Two orders arrive for the last unit of a SKU. The first component of this Java backend project defines when a reservation succeeds and tests that exactly one order gets the unit.

## Run the checks

With JDK 21 installed, run `sh check.sh`. It compiles with warnings treated as errors, exercises invalid quantities and insufficient stock, then runs 100 two-thread races. It requires no external dependencies.

## Implementation roadmap

- [x] Implement the reservation contract for a shared inventory object.
- [ ] Persist inventory and reservation IDs in PostgreSQL. Race independent database connections.
- [ ] Add a Spring Boot endpoint and replay a reservation after a lost response.
- [ ] Connect orders to mock payments using an outbox and compensating actions.

See the [inventory design](docs/inventory.md) for concurrency guarantees and interview questions.

Developed with AI assistance as a portfolio exercise.
