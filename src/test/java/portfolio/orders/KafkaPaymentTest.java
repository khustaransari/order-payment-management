package portfolio.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;

@SpringBootTest(properties = {
        "orders.kafka-payment.enabled=true",
        "orders.kafka-payment.delay-ms=600000"
})
@EmbeddedKafka(kraft = true, partitions = 3, topics = KafkaPaymentRelay.TOPIC,
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class KafkaPaymentTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private KafkaPaymentRelay relay;

    @Autowired
    private KafkaPaymentConsumer consumer;

    @Test
    void sendsPendingCommandAndRepeatedDeliveryDoesNotRestoreStockTwice() {
        UUID orderId = UUID.randomUUID();
        String sku = orderId.toString();
        jdbc.update("INSERT INTO inventory VALUES (?, 1)", sku);
        assertThat(jdbc.queryForObject("SELECT place_order(?, ?, 1, false, true)",
                String.class, orderId, sku)).isEqualTo("PENDING");

        assertThat(relay.publishNext()).isTrue();
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE order_id = ?",
                        String.class, orderId)).isEqualTo("PAYMENT_DECLINED"));

        consumer.consume(orderId.toString());
        assertThat(jdbc.queryForObject("SELECT available FROM inventory WHERE sku = ?",
                Integer.class, sku)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT published_at IS NOT NULL AND processed_at IS NOT NULL
                FROM payment_outbox WHERE order_id = ?
                """, Boolean.class, orderId)).isTrue();
        assertThat(relay.publishNext()).isFalse();
    }
}
