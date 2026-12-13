package com.marketplace.platform.application;

/**
 * Minimal public health report (FR-102).
 *
 * @param status aggregate status, {@code UP} or {@code DOWN}
 * @param db database status, {@code UP} or {@code DOWN}
 */
public record HealthReport(String status, String db) {

    public static final String UP = "UP";
    public static final String DOWN = "DOWN";

    public static HealthReport of(boolean databaseReachable) {
        return new HealthReport(databaseReachable ? UP : DOWN, databaseReachable ? UP : DOWN);
    }

    public boolean isUp() {
        return UP.equals(status);
    }
}
