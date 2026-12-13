package com.marketplace.platform.application;

import com.marketplace.platform.domain.DatabaseHealthPort;
import org.springframework.stereotype.Service;

/**
 * Cheap anonymous health check for the public API (FR-102).
 */
@Service
public class HealthService {

    private final DatabaseHealthPort databaseHealth;

    public HealthService(DatabaseHealthPort databaseHealth) {
        this.databaseHealth = databaseHealth;
    }

    /**
     * Probes the database and reports service status.
     *
     * @return current health report
     */
    public HealthReport check() {
        return HealthReport.of(databaseHealth.isReachable());
    }
}
