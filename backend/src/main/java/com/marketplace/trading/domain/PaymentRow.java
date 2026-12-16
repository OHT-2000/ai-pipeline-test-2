package com.marketplace.trading.domain;

import java.time.Instant;

/** Captured simulated payment summary. */
public record PaymentRow(String provider, String status, Instant capturedAt) {
}
