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
class InventoryApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void resetTestStock() {
        jdbc.execute("TRUNCATE inventory_reservation, inventory");
        jdbc.update("INSERT INTO inventory(sku, available) VALUES ('last-unit', 1)");
    }

    @Test
    void retryAfterDiscardingFirstResponseReplaysSuccess() throws Exception {
        UUID key = UUID.randomUUID();
        reserve(key, "1").andExpect(status().isOk());
        reserve(key, "1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationId").value(key.toString()))
                .andExpect(jsonPath("$.accepted").value(true));
        assertThat(jdbc.queryForObject("SELECT available FROM inventory", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_reservation", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void reusingKeyWithDifferentQuantityReturnsConflict() throws Exception {
        UUID key = UUID.randomUUID();
        reserve(key, "2").andExpect(jsonPath("$.accepted").value(false));
        reserve(key, "1").andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT available FROM inventory", Integer.class)).isEqualTo(1);
    }

    @Test
    void invalidQuantitiesNeverClaimReservationId() throws Exception {
        UUID key = UUID.randomUUID();
        reserve(key, "0").andExpect(status().isBadRequest());
        reserve(key, "1.5").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM inventory_reservation", Integer.class))
                .isZero();
        reserve(key, "1").andExpect(jsonPath("$.accepted").value(true));
    }

    private ResultActions reserve(UUID key, String quantity) throws Exception {
        return mvc.perform(post("/inventory/reservations")
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content("{\"sku\":\"last-unit\",\"quantity\":" + quantity + "}"));
    }
}
