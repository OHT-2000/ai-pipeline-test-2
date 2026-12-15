package com.marketplace.identity.application;

import com.marketplace.identity.domain.AccountStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.modulith.NamedInterface;

/**
 * Authenticated principal loaded from the database per request (ADR-004).
 *
 * @param id account id
 * @param email email
 * @param displayName display name
 * @param roles effective roles
 * @param status account status
 */
@NamedInterface("identity")
public record CurrentUser(UUID id, String email, String displayName, List<String> roles, AccountStatus status) {

    public CurrentUser {
        roles = List.copyOf(roles);
    }
}
