package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

import com.marketplace.selling.application.MediaCollector;
import com.marketplace.selling.domain.ListingRepository;
import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.trading.application.TradingService;
import com.marketplace.trading.infrastructure.TradingScheduler;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@Tag("feature-012")
@Tag("regression")
@DisplayName("FEAT-012: scheduled job failure observability")
@TestPropertySource(properties = {
        "marketplace.auth.rate-limit-enabled=false",
        "marketplace.media.gc-initial-delay-ms=86400000",
        "marketplace.media.gc-interval-ms=86400000",
        "marketplace.trading.job-initial-delay-ms=86400000",
        "marketplace.trading.job-interval-ms=86400000",
        "marketplace.bidding.close-initial-delay-ms=86400000",
        "marketplace.bidding.close-interval-ms=86400000"
})
class ScheduledJobObservabilityIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TradingScheduler tradingScheduler;

    @Autowired
    private MediaCollector mediaCollector;

    @Autowired
    private MeterRegistry registry;

    @MockitoBean
    private TradingService tradingService;

    @MockitoBean
    private ListingRepository listingRepository;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE TABLE scheduled_job_run");
    }

    @Test
    @DisplayName("AC-135: order maintenance failure records a FAILED row and increments the failure counter")
    void orderMaintenanceFailureIsRecorded() {
        when(tradingService.expireOrders()).thenThrow(new IllegalStateException("expire failed"));
        double before = jobFailureCounter();

        assertThatThrownBy(() -> tradingScheduler.run())
                .isInstanceOf(IllegalStateException.class);

        Map<String, Object> run = lastRun(TradingScheduler.JOB_NAME);
        assertThat(run.get("status")).isEqualTo("FAILED");
        assertThat(((Number) run.get("failed_count")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(jobFailureCounter() - before).isEqualTo(1.0);
    }

    @Test
    @DisplayName("AC-135: order maintenance success records claimed counts and a SUCCESS row")
    void orderMaintenanceSuccessIsRecorded() {
        when(tradingService.expireOrders()).thenReturn(2);
        when(tradingService.autoCompleteOrders()).thenReturn(1);

        tradingScheduler.run();

        Map<String, Object> run = lastRun(TradingScheduler.JOB_NAME);
        assertThat(run.get("status")).isEqualTo("SUCCESS");
        assertThat(((Number) run.get("claimed_count")).intValue()).isEqualTo(3);
        assertThat(((Number) run.get("failed_count")).intValue()).isZero();
    }

    @Test
    @DisplayName("AC-135: media GC failure records a FAILED row and increments the failure counter")
    void mediaGcFailureIsRecorded() {
        when(listingRepository.findOrphanMedia(any(), anyInt()))
                .thenThrow(new IllegalStateException("media failed"));
        double before = jobFailureCounter();

        assertThatThrownBy(() -> mediaCollector.collect())
                .isInstanceOf(IllegalStateException.class);

        Map<String, Object> run = lastRun(MediaCollector.JOB_NAME);
        assertThat(run.get("status")).isEqualTo("FAILED");
        assertThat(((Number) run.get("failed_count")).intValue()).isGreaterThanOrEqualTo(1);
        assertThat(jobFailureCounter() - before).isEqualTo(1.0);
    }

    @Test
    @DisplayName("AC-135: media GC success records claimed counts and a SUCCESS row")
    void mediaGcSuccessIsRecorded() {
        when(listingRepository.findOrphanMedia(any(), anyInt())).thenReturn(List.of());

        assertThat(mediaCollector.collect()).isZero();

        Map<String, Object> run = lastRun(MediaCollector.JOB_NAME);
        assertThat(run.get("status")).isEqualTo("SUCCESS");
        assertThat(((Number) run.get("claimed_count")).intValue()).isZero();
        assertThat(((Number) run.get("failed_count")).intValue()).isZero();
    }

    private Map<String, Object> lastRun(String jobName) {
        return jdbc.queryForMap("""
                SELECT job_name, status, claimed_count, failed_count
                FROM scheduled_job_run
                WHERE job_name = ?
                ORDER BY id DESC
                LIMIT 1
                """, jobName);
    }

    private double jobFailureCounter() {
        return registry.getMeters().stream()
                .filter(Counter.class::isInstance)
                .map(Counter.class::cast)
                .filter(counter -> counter.getId().getName().contains("scheduled_job_failures"))
                .mapToDouble(Counter::count)
                .sum();
    }
}
