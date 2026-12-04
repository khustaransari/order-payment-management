package portfolio.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

@SpringBootTest(properties = {
        "orders.kafka-payment.enabled=true",
        "orders.kafka-payment.delay-ms=600000"
})
@EmbeddedKafka(kraft = true, partitions = 3, topics = {KafkaPaymentRelay.TOPIC, KafkaPaymentRelay.TOPIC + "-dlt"},
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class KafkaPaymentTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private KafkaPaymentRelay relay;

    @Autowired
    private KafkaPaymentConsumer consumer;

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private EmbeddedKafkaBroker broker;

    @Autowired
    private MeterRegistry metrics;

    @BeforeEach
    void resetOrders() {
        jdbc.execute("TRUNCATE payment_outbox, orders, inventory");
    }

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
    @Test
    void isolatesFailedCommandAndProcessesNextRecordOnSamePartition() throws Exception {
        var deadLetterCounter = metrics.counter("orders.payment.deadletter.published");
        double before = deadLetterCounter.count();
        UUID failedOrder = UUID.randomUUID();
        UUID goodOrder = UUID.randomUUID();
        String failedSku = failedOrder.toString();
        String goodSku = goodOrder.toString();
        jdbc.update("INSERT INTO inventory VALUES (?, 1), (?, 1)", failedSku, goodSku);
        assertThat(jdbc.queryForObject("SELECT place_order(?, ?, 1, false, true)",
                String.class, failedOrder, failedSku)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT place_order(?, ?, 1, true, true)",
                String.class, goodOrder, goodSku)).isEqualTo("PENDING");

        // Remove the row needed for compensation to force a repeatable processing failure.
        jdbc.update("DELETE FROM inventory WHERE sku = ?", failedSku);
        String deadLetterTopic = KafkaPaymentRelay.TOPIC + "-dlt";
        var config = KafkaTestUtils.consumerProps("dead-letter-test", "false", broker);
        try (var deadLetters = new KafkaConsumer<>(config,
                new StringDeserializer(), new StringDeserializer())) {
            broker.consumeFromAnEmbeddedTopic(deadLetters, deadLetterTopic);
            kafka.send(KafkaPaymentRelay.TOPIC, 0, failedOrder.toString(), failedOrder.toString())
                    .get(10, TimeUnit.SECONDS);
            kafka.send(KafkaPaymentRelay.TOPIC, 0, goodOrder.toString(), goodOrder.toString())
                    .get(10, TimeUnit.SECONDS);

            var record = KafkaTestUtils.getSingleRecord(deadLetters, deadLetterTopic,
                    Duration.ofSeconds(30));
            assertThat(record.key()).isEqualTo(failedOrder.toString());
            assertThat(record.value()).isEqualTo(failedOrder.toString());
            assertThat(record.partition()).isZero();
        }

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE order_id = ?",
                        String.class, goodOrder)).isEqualTo("CONFIRMED"));
        assertThat(deadLetterCounter.count()).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject("SELECT status FROM orders WHERE order_id = ?",
                String.class, failedOrder)).isEqualTo("PENDING");
    }
}
