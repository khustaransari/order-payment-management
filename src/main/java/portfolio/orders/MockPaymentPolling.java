package portfolio.orders;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "orders.mock-payment-worker.enabled", havingValue = "true")
class MockPaymentPolling {

    private final MockPaymentWorker worker;

    MockPaymentPolling(MockPaymentWorker worker) {
        this.worker = worker;
    }

    @Scheduled(fixedDelayString = "${orders.mock-payment-worker.delay-ms:1000}")
    void poll() {
        worker.processNext();
    }
}
