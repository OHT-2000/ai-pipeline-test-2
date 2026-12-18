package com.marketplace.privacy.api;

import java.util.UUID;

/**
 * Request bodies for the privacy endpoints.
 */
public final class PrivacyRequests {

    private PrivacyRequests() {
    }

    /**
     * Optional subject id; a different id is rejected with 403 (AC-229).
     *
     * @param userId subject id supplied by the caller
     */
    public record ActorScoped(UUID userId) {
    }

    /**
     * Admin status update body.
     *
     * @param status target status, COMPLETED or CANCELLED
     */
    public record StatusUpdate(String status) {
    }
}
