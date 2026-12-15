package com.marketplace.access.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Administrative user projection from contracts/api-v1.md §4.
 *
 * @param id account id
 * @param email email
 * @param displayName display name
 * @param roles effective roles
 * @param status account status
 * @param createdAt creation time
 * @param lastLoginAt last successful login, when present
 */
public record AdminUserView(UUID id, String email, String displayName, List<String> roles, String status,
        Instant createdAt, Instant lastLoginAt) {

    public AdminUserView {
        roles = List.copyOf(roles);
    }
}
