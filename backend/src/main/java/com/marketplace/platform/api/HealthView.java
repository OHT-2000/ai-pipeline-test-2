package com.marketplace.platform.api;

/**
 * Public health response (FR-102, AC-001).
 *
 * @param status aggregate service status
 * @param db database status
 * @param version application version
 */
public record HealthView(String status, String db, String version) {
}
