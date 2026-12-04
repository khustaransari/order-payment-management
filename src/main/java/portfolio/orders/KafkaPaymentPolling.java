package portfolio.orders;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.backoff.FixedBackOff;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "orders.kafka-payment.enabled", havingValue = "true")
class KafkaPaymentPolling {

    private final KafkaPaymentRelay relay;

    KafkaPaymentPolling(KafkaPaymentRelay relay) {
        this.relay = relay;
    }

    @Scheduled(fixedDelayString = "${orders.kafka-payment.delay-ms:1000}",
            initialDelayString = "${orders.kafka-payment.delay-ms:1000}")
    void publish() {
        relay.publishNext();
    }

    @Bean
    NewTopic mockPaymentTopic() {
        return TopicBuilder.name(KafkaPaymentRelay.TOPIC).partitions(3).build();
    }

    @Bean
    NewTopic mockPaymentDeadLetterTopic() {
        return TopicBuilder.name(KafkaPaymentRelay.TOPIC + "-dlt").partitions(3).build();
    }

    @Bean
    DefaultErrorHandler paymentErrorHandler(KafkaTemplate<String, String> kafka, MeterRegistry registry) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka);
        recoverer.setFailIfSendResultIsError(true);
        recoverer.setWaitForSendResultTimeout(Duration.ofSeconds(10));
        var handler = new DefaultErrorHandler(recoverer, new FixedBackOff(1_000L, 2L));
        handler.addNotRetryableExceptions(IllegalArgumentException.class);
        Counter recovered = Counter.builder("orders.payment.deadletter.published")
                .description("Acknowledged dead-letter publications from the payment listener")
                .register(registry);
        handler.setRetryListeners(new RetryListener() {
            @Override
            public void failedDelivery(ConsumerRecord<?, ?> record, Exception cause, int attempt) {
                // Track successful recovery separately from delivery failures.
            }

            @Override
            public void recovered(ConsumerRecord<?, ?> record, Exception cause) {
                recovered.increment();
            }
        });
        return handler;
    }
}
