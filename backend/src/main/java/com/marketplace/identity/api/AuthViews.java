package com.marketplace.identity.api;

import com.marketplace.identity.application.ConsentSummary;
import com.marketplace.identity.application.ErasureStatus;
import com.marketplace.identity.application.ProfileView;
import com.marketplace.identity.application.UserSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response DTOs for authentication and profile endpoints.
 */
public final class AuthViews {

    private AuthViews() {
    }

    /**
     * Safe user view.
     *
     * @param id account id
     * @param email email
     * @param displayName display name
     * @param roles effective roles
     * @param status account status
     */
    public record User(UUID id, String email, String displayName, List<String> roles, String status) {

        public User {
            roles = List.copyOf(roles);
        }

        public static User from(UserSummary summary) {
            return new User(summary.id(), summary.email(), summary.displayName(), summary.roles(), summary.status());
        }
    }

    /**
     * Registration/login response; refresh-only fields are omitted when null.
     *
     * @param user user view
     * @param accessToken access token
     * @param expiresInSeconds access-token lifetime
     */
    public record Registered(User user, String accessToken) {
    }

    /**
     * Login response.
     *
     * @param user user view
     * @param accessToken access token
     * @param expiresInSeconds access-token lifetime
     * @param privacy latest erasure state for a pending-deletion account, or null
     */
    public record LoggedIn(User user, String accessToken, int expiresInSeconds, ErasureStatus privacy) {
    }

    /**
     * Refresh response.
     *
     * @param accessToken access token
     * @param expiresInSeconds access-token lifetime
     */
    public record Refreshed(String accessToken, int expiresInSeconds) {
    }

    /**
     * Owner profile response.
     *
     * @param id account id
     * @param email email
     * @param displayName display name
     * @param phone phone
     * @param city city
     * @param contactSharingEnabled sharing setting
     * @param roles effective roles
     * @param status account status
     * @param createdAt creation timestamp
     * @param consents consent evidence
     */
    public record Profile(
            UUID id,
            String email,
            String displayName,
            String phone,
            String city,
            boolean contactSharingEnabled,
            List<String> roles,
            String status,
            Instant createdAt,
            List<Consent> consents) {

        public Profile {
            roles = List.copyOf(roles);
            consents = List.copyOf(consents);
        }

        public static Profile from(ProfileView view) {
            return new Profile(view.id(), view.email(), view.displayName(), view.phone(), view.city(),
                    view.contactSharingEnabled(), view.roles(), view.status(), view.createdAt(),
                    view.consents().stream().map(Consent::from).toList());
        }
    }

    /**
     * Consent evidence response.
     *
     * @param type consent type
     * @param documentVersion accepted version
     * @param grantedAt grant time
     * @param revokedAt withdrawal time
     */
    public record Consent(String type, String documentVersion, Instant grantedAt, Instant revokedAt) {

        public static Consent from(ConsentSummary summary) {
            return new Consent(summary.type(), summary.documentVersion(), summary.grantedAt(),
                    summary.revokedAt());
        }
    }
}
