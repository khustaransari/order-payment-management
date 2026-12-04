package portfolio.orders;

import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Endpoint(id = "paymentqueue")
public class PaymentQueueEndpoint {

    private final JdbcTemplate jdbc;

    public PaymentQueueEndpoint(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @ReadOperation
    public QueueSnapshot snapshot() {
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE published_at IS NULL) AS unpublished,
                       count(*) FILTER (WHERE published_at IS NOT NULL) AS awaiting_outcome,
                       COALESCE(GREATEST(0,
                           EXTRACT(EPOCH FROM statement_timestamp() - min(enqueued_at))), 0)
                           AS oldest_age_seconds
                FROM payment_outbox
                WHERE processed_at IS NULL
                """, (row, index) -> new QueueSnapshot(
                        row.getLong("unpublished"),
                        row.getLong("awaiting_outcome"),
                        row.getDouble("oldest_age_seconds")));
    }

    public record QueueSnapshot(long unpublished, long awaitingOutcome, double oldestAgeSeconds) {}
}
