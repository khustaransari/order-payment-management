package portfolio.orders;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class MockPaymentWorker {

    private final JdbcTemplate jdbc;

    public MockPaymentWorker(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID processNext() {
        return jdbc.queryForObject("SELECT process_mock_payment()", UUID.class);
    }
}
