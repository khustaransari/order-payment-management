package portfolio.orders;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "orders.kafka-payment.enabled", havingValue = "true")
public class KafkaPaymentConsumer {

    private final JdbcTemplate jdbc;

    public KafkaPaymentConsumer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @KafkaListener(topics = KafkaPaymentRelay.TOPIC, groupId = "portfolio-mock-payment")
    public void consume(String orderId) {
        jdbc.queryForObject("SELECT finish_mock_payment(?)", Boolean.class, UUID.fromString(orderId));
    }
}
