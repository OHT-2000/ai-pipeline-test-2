package testonly.http;

import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Registers the test-only endpoints in a test context only.
 */
@TestConfiguration
public class TestEndpointsConfiguration {

    @Bean
    TestEndpointsController testEndpointsController(ProblemDetailsFactory problems) {
        return new TestEndpointsController(problems);
    }
}
