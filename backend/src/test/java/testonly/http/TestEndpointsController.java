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
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoints exercising the platform contracts. Deliberately outside the application
 * component-scan base package so the production route set stays limited to the contract.
 */
@RestController
public class TestEndpointsController {

    private final ProblemDetailsFactory problems;
    private final AtomicInteger counter = new AtomicInteger();
    private final AtomicInteger slowCounter = new AtomicInteger();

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

    @PostMapping("/api/v1/test/slow-counter")
    public Map<String, Integer> slowCounter() throws InterruptedException {
        Thread.sleep(500);
        return Map.of("count", slowCounter.incrementAndGet());
    }

    @GetMapping("/api/v1/test/slow-counter/count")
    public Map<String, Integer> slowCounterCount() {
        return Map.of("count", slowCounter.get());
    }

    @GetMapping("/api/v1/test/param")
    public Map<String, String> requiredParam(@RequestParam String value) {
        return Map.of("value", value);
    }

    @GetMapping("/api/v1/test/number")
    public Map<String, Integer> numericParam(@RequestParam int value) {
        return Map.of("value", value);
    }

    @GetMapping("/api/v1/test/bind")
    public Map<String, Object> boundQuery(@ModelAttribute SampleQuery query) {
        return Map.of("title", query.getTitle(), "quantity", query.getQuantity());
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
     * Query object used to exercise framework binding failures.
     */
    public static class SampleQuery {

        private String title;
        private int quantity;

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public int getQuantity() {
            return quantity;
        }

        public void setQuantity(int quantity) {
            this.quantity = quantity;
        }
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
