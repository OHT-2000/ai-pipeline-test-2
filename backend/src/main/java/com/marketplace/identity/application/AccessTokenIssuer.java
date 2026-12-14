package com.marketplace.identity.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Issues short-lived access tokens for authenticated sessions.
 */
public interface AccessTokenIssuer {

    String issue(UUID userId, List<String> roles, int version, Instant now);

    long ttlSeconds();
}
