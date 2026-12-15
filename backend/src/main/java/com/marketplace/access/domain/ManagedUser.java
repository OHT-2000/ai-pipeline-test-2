package com.marketplace.access.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * User row used by administration use cases.
 *
 * @param id account id
 * @param email email
 * @param displayName display name
 * @param roles stored roles; USER is implicit
 * @param status account status
 * @param createdAt creation time
 * @param lastLoginAt last successful login
 */
public record ManagedUser(UUID id, String email, String displayName, List<String> roles, String status,
        Instant createdAt, Instant lastLoginAt) {

    public ManagedUser {
        roles = List.copyOf(roles);
    }

    public boolean hasRole(String role) {
        return "USER".equals(role) || roles.contains(role);
    }
}
