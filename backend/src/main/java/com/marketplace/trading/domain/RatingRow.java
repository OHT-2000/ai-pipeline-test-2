package com.marketplace.trading.domain;

import java.time.Instant;

/** One immutable order rating. */
public record RatingRow(int stars, Instant createdAt) {
}
