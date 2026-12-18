package com.marketplace.identity.application;

import org.springframework.modulith.NamedInterface;
import java.util.Optional;
import java.util.UUID;

/**
 * Supplies the latest erasure state when a pending-deletion account logs in.
 */
@NamedInterface("identity")
public interface PrivacyStatusPort {

    /**
     * Finds the latest erasure request for an account.
     *
     * @param userId account id
     * @return erasure state when a request exists
     */
    Optional<ErasureStatus> latestErasure(UUID userId);
}
