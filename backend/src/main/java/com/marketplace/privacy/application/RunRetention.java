package com.marketplace.privacy.application;

import com.marketplace.platform.domain.ClockPort;
import com.marketplace.privacy.domain.ExportArchive;
import com.marketplace.privacy.domain.PrivacyRepository;
import com.marketplace.privacy.domain.PrivacyRequest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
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
    private final ExportArchive archive;
    private final ClockPort clock;
    private final int refreshTokenDays;
    private final int loginAttemptDays;
    private final int idempotencyKeyHours;
    private final int metricDays;
    private final int archiveBatchSize;

    public RunRetention(PrivacyRepository repository, ExportArchive archive, ClockPort clock,
            @Value("${marketplace.privacy.refresh-token-retention-days:30}") int refreshTokenDays,
            @Value("${marketplace.privacy.login-attempt-retention-days:90}") int loginAttemptDays,
            @Value("${marketplace.privacy.idempotency-key-retention-hours:24}") int idempotencyKeyHours,
            @Value("${marketplace.privacy.metric-retention-days:730}") int metricDays,
            @Value("${marketplace.privacy.archive-purge-batch:100}") int archiveBatchSize) {
        this.repository = repository;
        this.archive = archive;
        this.clock = clock;
        this.refreshTokenDays = Math.max(1, refreshTokenDays);
        this.loginAttemptDays = Math.max(1, loginAttemptDays);
        this.idempotencyKeyHours = Math.max(1, idempotencyKeyHours);
        this.metricDays = Math.max(1, metricDays);
        this.archiveBatchSize = Math.max(1, archiveBatchSize);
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
        int bannerStats = repository.deleteOldBannerStats(metricCutoff);
        int archives = purgeExpiredArchives(now);
        return new RetentionOutcome(refreshTokens, loginAttempts, idempotencyKeys, metrics, bannerStats,
                archives);
    }

    private int purgeExpiredArchives(Instant now) {
        List<PrivacyRequest> expired = repository.findExpiredExportArchives(now, archiveBatchSize);
        int deleted = 0;
        for (PrivacyRequest request : expired) {
            if (request.archivePath() != null && archive.delete(request.archivePath())
                    && repository.clearArchive(request.id(), now)) {
                deleted++;
            }
        }
        return deleted;
    }

    /**
     * Deleted rows per retention target.
     *
     * @param refreshTokens expired refresh tokens
     * @param loginAttempts old login attempts
     * @param idempotencyKeys old idempotency keys
     * @param metrics old metric days
     * @param bannerStats old banner statistic days
     * @param archives expired export archives
     */
    public record RetentionOutcome(int refreshTokens, int loginAttempts, int idempotencyKeys, int metrics,
            int bannerStats, int archives) {

        /**
         * Total items deleted by the run.
         *
         * @return sum of all targets
         */
        public int total() {
            return refreshTokens + loginAttempts + idempotencyKeys + metrics + bannerStats + archives;
        }
    }
}
