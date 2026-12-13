package com.marketplace.platform.api;

import com.marketplace.platform.application.HealthReport;
import com.marketplace.platform.application.HealthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Anonymous minimal health endpoint (FR-102, AC-001).
 */
@RestController
@RequestMapping("/api/v1")
public class HealthController {

    private final HealthService healthService;
    private final String version;

    public HealthController(HealthService healthService,
            @Value("${marketplace.version:${spring.application.version:dev}}") String version) {
        this.healthService = healthService;
        this.version = version;
    }

    @GetMapping("/health")
    public ResponseEntity<HealthView> health() {
        HealthReport report = healthService.check();
        HttpStatus status = report.isUp() ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(status).body(new HealthView(report.status(), report.db(), version));
    }
}
