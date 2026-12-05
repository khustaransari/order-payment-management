# Run the order and payment demo with Docker Compose

Docker Compose starts PostgreSQL, a single Kafka broker, and the Spring Boot app. Only the app publishes a port on the host, at `127.0.0.1:8080`. PostgreSQL and Kafka are reachable inside the Compose network using the service names `postgres` and `kafka`.

```sh
docker compose up --build --wait
python3 tests/smoke_compose.py
curl -fsS http://127.0.0.1:8080/actuator/paymentqueue
docker compose down
```

Compose starts the app after PostgreSQL accepts TCP connections and Kafka answers a metadata request. The smoke test also waits for the app's HTTP health endpoint. It seeds a unique SKU in PostgreSQL, then submits orders through the app's HTTP endpoint. The same test runs in GitHub Actions.

Copy `.env.example` to `.env` to set environment overrides. If you change `ORDER_HTTP_PORT`, pass the corresponding URL as the first argument to the smoke test. PostgreSQL data and Kafka logs use named volumes. PostgreSQL runs the SQL files in `db/` only when initializing a new volume. For a database that already has data, apply any outstanding migrations explicitly in sequence. The default database credentials and plaintext broker are for this loopback-only demonstration.

**Interview follow-up.** Why does the broker advertise `kafka:9092`? The app uses the broker endpoint returned in Kafka metadata after connecting. A Spring Boot or Node.js client running inside Compose must be able to resolve that address. A broker that advertises `localhost` would send the app container back to itself.
