package portfolio.orders;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.sql.SQLException;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class OrderController {

    private final JdbcTemplate jdbc;

    public OrderController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostMapping("/orders")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResult place(
            @RequestHeader("Idempotency-Key") UUID orderId,
            @Valid @RequestBody OrderRequest request) {
        return place(orderId, request, false);
    }

    @PostMapping("/orders/async")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public OrderResult queue(
            @RequestHeader("Idempotency-Key") UUID orderId,
            @Valid @RequestBody OrderRequest request) {
        return place(orderId, request, true);
    }

    private OrderResult place(UUID orderId, OrderRequest request, boolean deferPayment) {
        try {
            String status = jdbc.queryForObject(
                    "SELECT place_order(?, ?, ?, ?, ?)", String.class,
                    orderId, request.sku(), request.quantity(), request.mockPaymentApproved(),
                    deferPayment);
            return new OrderResult(orderId, status);
        } catch (DataAccessException failure) {
            if (failure.getMostSpecificCause() instanceof SQLException sqlFailure
                    && "22023".equals(sqlFailure.getSQLState())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Order ID already used with different inputs", failure);
            }
            throw failure;
        }
    }

    public record OrderRequest(
            @NotBlank @Size(max = 128) String sku,
            @NotNull @Positive Integer quantity,
            @NotNull Boolean mockPaymentApproved) {}

    public record OrderResult(UUID orderId, String status) {}
}
