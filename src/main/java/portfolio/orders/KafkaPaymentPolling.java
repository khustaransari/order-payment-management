package portfolio.orders;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.backoff.FixedBackOff;
import org.apache.kafka.clients.admin.NewTopic;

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
    DefaultErrorHandler paymentErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(1_000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
