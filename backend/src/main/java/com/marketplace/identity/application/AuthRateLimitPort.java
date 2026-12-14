package com.marketplace.identity.application;

import java.time.Duration;
import java.util.Optional;

/**
 * Applies identity endpoint abuse limits.
 */
public interface AuthRateLimitPort {

    Optional<Long> check(String key, int limit, Duration window);
}
