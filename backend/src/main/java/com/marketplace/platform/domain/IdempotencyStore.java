package com.marketplace.platform.domain;

import java.util.Optional;
import java.util.UUID;

/**
 * Replay protection store for mutating requests (RULE-105, DB-026).
 *
 * <p>The table and filter are part of the platform baseline; features that need idempotency enable
 * the filter and populate this store.
 */
public interface IdempotencyStore {

    /**
     * Looks up a stored response.
     *
     * @param userId acting user id
     * @param key client supplied idempotency key
     * @return the stored response when present
     */
    Optional<StoredResponse> find(UUID userId, String key);

    /**
     * Stores a response for replay.
     *
     * @param userId acting user id
     * @param key client supplied idempotency key
     * @param endpoint request endpoint
     * @param response response to store
     */
    void save(UUID userId, String key, String endpoint, StoredResponse response);

    /**
     * Stored response record.
     *
     * @param requestHash hash of the original request body
     * @param status HTTP status of the original response
     * @param body serialized original response body
     */
    record StoredResponse(String requestHash, int status, String body) {
    }
}
