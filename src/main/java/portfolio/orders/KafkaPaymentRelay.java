package portfolio.orders;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "orders.kafka-payment.enabled", havingValue = "true")
public class KafkaPaymentRelay {

    static final String TOPIC = "portfolio.mock-payment-requested.v1";

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;

    public KafkaPaymentRelay(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka) {
        this.jdbc = jdbc;
        this.kafka = kafka;
    }

    @Transactional
    public boolean publishNext() {
        var pending = jdbc.query("""
                SELECT order_id FROM payment_outbox
                WHERE processed_at IS NULL AND published_at IS NULL
                ORDER BY enqueued_at, order_id
                LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (row, index) -> row.getObject("order_id", UUID.class));
        if (pending.isEmpty()) {
            return false;
        }

        UUID orderId = pending.getFirst();
        String message = orderId.toString();
        try {
            kafka.send(TOPIC, message, message).get(5, TimeUnit.SECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing a payment command", failure);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("Kafka did not acknowledge the payment command", failure);
        }

        jdbc.update("""
                UPDATE payment_outbox SET published_at = clock_timestamp() WHERE order_id = ?
                """, orderId);
        return true;
    }
}
