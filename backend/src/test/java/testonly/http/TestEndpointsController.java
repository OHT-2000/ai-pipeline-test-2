package testonly.http;

import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoints exercising the platform contracts. Deliberately outside the application
 * component-scan base package so the production route set stays limited to the contract.
 */
@RestController
public class TestEndpointsController {

    private final ProblemDetailsFactory problems;
    private final AtomicInteger counter = new AtomicInteger();

    public TestEndpointsController(ProblemDetailsFactory problems) {
        this.problems = problems;
    }

    @GetMapping("/api/v1/test/result-err")
    public ResponseEntity<?> resultErr(HttpServletRequest request) {
        return ResultHttpMapper.toResponse(
                Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found"), request, problems);
    }

    @PostMapping("/api/v1/test/validate")
    public ResponseEntity<Void> validate(@Valid @RequestBody SampleRequest request) {
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/test/boom")
    public void boom() {
        throw new IllegalStateException("secret internal detail: select * from app_user");
    }

    @GetMapping("/api/v1/test/dependency")
    public void dependency() {
        throw new CannotReachDatabaseException("database down");
    }

    @PostMapping("/api/v1/test/counter")
    public Map<String, Integer> counter() {
        return Map.of("count", counter.incrementAndGet());
    }

    /**
     * Sample request body for validation tests.
     *
     * @param title required title
     * @param quantity positive quantity
     */
    public record SampleRequest(@NotBlank String title, @Min(1) int quantity) {
    }

    /**
     * Stand-in for a lost database connection.
     */
    static final class CannotReachDatabaseException extends DataAccessResourceFailureException {

        private CannotReachDatabaseException(String message) {
            super(message);
        }
    }
}
