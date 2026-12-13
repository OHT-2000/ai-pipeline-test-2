package com.marketplace.platform.infrastructure.config;

import com.marketplace.platform.domain.ClockPort;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * System UTC clock adapter (RULE-103).
 */
@Component
public class SystemClockAdapter implements ClockPort {

    @Override
    public Instant now() {
        return Instant.now();
    }
}
