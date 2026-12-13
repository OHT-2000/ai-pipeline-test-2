package com.marketplace.platform.domain;

import java.time.Instant;

/**
 * UTC clock port so time-dependent rules stay testable (RULE-103).
 */
public interface ClockPort {

    /**
     * Current instant in UTC.
     *
     * @return the current instant
     */
    Instant now();
}
