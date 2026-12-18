package com.marketplace.privacy.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.privacy.domain.PrivacyRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes operational data past its retention window (FR-1308, RULE-1308, AC-147).
 *
 * <p>Audit rows (24 months) and financial records are deliberately outside this job.
 */
@Service
public class RunRetention {

    public static final String JOB_NAME = "privacy-retention";

    private final PrivacyRepository repository;
    private final ClockPort clock;
    private final int refreshTokenDays;
    private final int loginAttemptDays;
    private final int idempotencyKeyHours;
    private final int metricDays;

    public RunRetention(PrivacyRepository repository, ClockPort clock,
            @Value("${marketplace.privacy.refresh-token-retention-days:30}") int refreshTokenDays,
            @Value("${marketplace.privacy.login-attempt-retention-days:90}") int loginAttemptDays,
            @Value("${marketplace.privacy.idempotency-key-retention-hours:24}") int idempotencyKeyHours,
            @Value("${marketplace.privacy.metric-retention-days:365}") int metricDays) {
        this.repository = repository;
        this.clock = clock;
        this.refreshTokenDays = Math.max(1, refreshTokenDays);
        this.loginAttemptDays = Math.max(1, loginAttemptDays);
        this.idempotencyKeyHours = Math.max(1, idempotencyKeyHours);
        this.metricDays = Math.max(1, metricDays);
    }

    /**
     * Deletes one batch per retention target.
     *
     * @return deleted row counts
     */
    @Transactional
    public RetentionOutcome runOnce() {
        Instant now = clock.now();
        int refreshTokens = repository.deleteExpiredRefreshTokens(now.minus(Duration.ofDays(refreshTokenDays)));
        int loginAttempts = repository.deleteOldLoginAttempts(now.minus(Duration.ofDays(loginAttemptDays)));
        int idempotencyKeys = repository.deleteOldIdempotencyKeys(now.minus(Duration.ofHours(idempotencyKeyHours)));
        LocalDate metricCutoff = LocalDate.ofInstant(now, ZoneOffset.UTC).minusDays(metricDays);
        int metrics = repository.deleteOldMetrics(metricCutoff);
        return new RetentionOutcome(refreshTokens, loginAttempts, idempotencyKeys, metrics);
    }

    /**
     * Deleted rows per retention target.
     *
     * @param refreshTokens expired refresh tokens
     * @param loginAttempts old login attempts
     * @param idempotencyKeys old idempotency keys
     * @param metrics old metric days
     */
    public record RetentionOutcome(int refreshTokens, int loginAttempts, int idempotencyKeys, int metrics) {

        /**
         * Total rows deleted by the run.
         *
         * @return sum of all targets
         */
        public int total() {
            return refreshTokens + loginAttempts + idempotencyKeys + metrics;
        }
    }
}
