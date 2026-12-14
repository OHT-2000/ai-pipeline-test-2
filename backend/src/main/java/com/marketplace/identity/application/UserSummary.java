package com.marketplace.identity.application;

import java.util.List;
import java.util.UUID;

/**
 * Safe user summary returned by authentication endpoints.
 *
 * @param id account id
 * @param email account email
 * @param displayName display name
 * @param roles effective roles
 * @param status account status
 */
public record UserSummary(UUID id, String email, String displayName, List<String> roles, String status) {

    public UserSummary {
        roles = List.copyOf(roles);
    }
}
