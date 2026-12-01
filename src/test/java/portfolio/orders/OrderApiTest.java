package portfolio.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@AutoConfigureMockMvc
@SpringBootTest
class OrderApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockPaymentWorker worker;

    @BeforeEach
    void reset() {
        jdbc.execute("TRUNCATE payment_outbox, orders, inventory");
        jdbc.update("INSERT INTO inventory VALUES ('demo-sku', 1)");
    }

    @Test
    void declinedPaymentRestoresStockAndRetryCannotRestoreTwice() throws Exception {
        UUID declined = UUID.randomUUID();
        order(declined, false).andExpect(jsonPath("$.status").value("PAYMENT_DECLINED"));
        assertStock(1);
        order(UUID.randomUUID(), true).andExpect(jsonPath("$.status").value("CONFIRMED"));
        order(declined, false).andExpect(jsonPath("$.status").value("PAYMENT_DECLINED"));
        assertStock(0);
    }

    @Test
    void successfulOrderReplaysAndRejectsChangedPaymentInput() throws Exception {
        UUID key = UUID.randomUUID();
        order(key, true).andExpect(jsonPath("$.status").value("CONFIRMED"));
        order(key, true).andExpect(jsonPath("$.status").value("CONFIRMED"));
        order(key, false).andExpect(status().isConflict());
        assertStock(0);
    }

    @Test
    void stockRejectionRemainsStableAfterReplenishment() throws Exception {
        jdbc.update("UPDATE inventory SET available = 0");
        UUID rejected = UUID.randomUUID();
        order(rejected, true).andExpect(jsonPath("$.status").value("OUT_OF_STOCK"));
        jdbc.update("UPDATE inventory SET available = 1");
        order(rejected, true).andExpect(jsonPath("$.status").value("OUT_OF_STOCK"));
        assertStock(1);
    }

    @Test
    void deferredDeclineRestoresStockAndProcessesOutboxOnce() throws Exception {
        UUID key = UUID.randomUUID();
        order("/orders/async", key, false).andExpect(jsonPath("$.status").value("PENDING"));
        order("/orders/async", key, false).andExpect(jsonPath("$.status").value("PENDING"));
        order(key, false).andExpect(status().isConflict());
        assertStock(0);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment_outbox", Integer.class))
                .isEqualTo(1);
        assertThat(worker.processNext()).isEqualTo(key);
        assertThat(worker.processNext()).isNull();
        order("/orders/async", key, false)
                .andExpect(jsonPath("$.status").value("PAYMENT_DECLINED"));
        assertStock(1);
    }

    @Test
    void deferredApprovalConsumesReservedStock() throws Exception {
        UUID key = UUID.randomUUID();
        order("/orders/async", key, true).andExpect(jsonPath("$.status").value("PENDING"));
        order("/orders/async", UUID.randomUUID(), true)
                .andExpect(jsonPath("$.status").value("OUT_OF_STOCK"));
        assertThat(worker.processNext()).isEqualTo(key);
        assertThat(worker.processNext()).isNull();
        order("/orders/async", key, true).andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertStock(0);
    }

    private ResultActions order(UUID key, boolean approve) throws Exception {
        return order("/orders", key, approve);
    }

    private ResultActions order(String path, UUID key, boolean approve) throws Exception {
        return mvc.perform(post(path)
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content("""
                        {"sku":"demo-sku","quantity":1,"mockPaymentApproved":%s}
                        """.formatted(approve)));
    }

    private void assertStock(int expected) {
        assertThat(jdbc.queryForObject("SELECT available FROM inventory", Integer.class))
                .isEqualTo(expected);
    }
}
