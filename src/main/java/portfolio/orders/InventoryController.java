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
public class InventoryController {

    private final JdbcTemplate jdbc;

    public InventoryController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostMapping("/inventory/reservations")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReservationResult reserve(
            @RequestHeader("Idempotency-Key") UUID reservationId,
            @Valid @RequestBody ReservationRequest request) {
        try {
            Boolean accepted = jdbc.queryForObject(
                    "SELECT reserve_inventory(?, ?, ?)",
                    Boolean.class, reservationId, request.sku(), request.quantity());
            return new ReservationResult(reservationId, Boolean.TRUE.equals(accepted));
        } catch (DataAccessException failure) {
            if (failure.getMostSpecificCause() instanceof SQLException sqlFailure
                    && "22023".equals(sqlFailure.getSQLState())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Reservation ID already used with different inputs", failure);
            }
            throw failure;
        }
    }

    public record ReservationRequest(
            @NotBlank @Size(max = 128) String sku,
            @NotNull @Positive Integer quantity) {}

    public record ReservationResult(UUID reservationId, boolean accepted) {}
}
