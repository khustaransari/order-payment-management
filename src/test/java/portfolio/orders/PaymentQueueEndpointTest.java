package portfolio.orders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

@AutoConfigureMockMvc
@SpringBootTest(properties = "management.endpoints.web.exposure.include=health,paymentqueue")
class PaymentQueueEndpointTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MockMvc mvc;

    @BeforeEach
    void resetQueue() {
        jdbc.execute("TRUNCATE payment_outbox, orders, inventory");
    }

    @Test
    void emptyQueueReportsZero() throws Exception {
        mvc.perform(get("/actuator/paymentqueue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unpublished").value(0))
                .andExpect(jsonPath("$.awaitingOutcome").value(0))
                .andExpect(jsonPath("$.oldestAgeSeconds").value(0.0));
    }

    @Test
    void reportsUnpublishedAndPublishedPendingRowsAndIgnoresCompletedWork() throws Exception {
        jdbc.update("INSERT INTO inventory VALUES ('queue-demo', 3)");
        UUID unpublished = enqueue();
        UUID published = enqueue();
        UUID completed = enqueue();
        jdbc.update("""
                UPDATE payment_outbox SET enqueued_at = statement_timestamp() - interval '5 minutes'
                WHERE order_id = ?
                """, unpublished);
        jdbc.update("UPDATE payment_outbox SET published_at = clock_timestamp() WHERE order_id = ?",
                published);
        jdbc.queryForObject("SELECT finish_mock_payment(?)", Boolean.class, completed);

        mvc.perform(get("/actuator/paymentqueue"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unpublished").value(1))
                .andExpect(jsonPath("$.awaitingOutcome").value(1))
                .andExpect(jsonPath("$.oldestAgeSeconds",
                        org.hamcrest.Matchers.greaterThanOrEqualTo(300.0)));
    }

    private UUID enqueue() {
        UUID orderId = UUID.randomUUID();
        jdbc.queryForObject("SELECT place_order(?, 'queue-demo', 1, true, true)",
                String.class, orderId);
        return orderId;
    }
}
