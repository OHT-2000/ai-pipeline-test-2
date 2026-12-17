package com.marketplace.trust.domain;

import java.util.List;
import java.util.UUID;

/**
 * Locked moderation view of an account.
 *
 * @param id account id
 * @param displayName display name
 * @param status account status
 * @param roles granted roles
 */
public record UserTarget(UUID id, String displayName, String status, List<String> roles) {

    public UserTarget {
        roles = List.copyOf(roles);
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
