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
     * Looks up a completed stored response.
     *
     * @param userId acting user id
     * @param key client supplied idempotency key
     * @return the stored response when a completed row exists
     */
    Optional<StoredResponse> find(UUID userId, String key);

    /**
     * Atomically reserves a key before the handler executes.
     *
     * @param userId acting user id
     * @param key client supplied idempotency key
     * @param endpoint request endpoint
     * @param requestHash hash of the request body
     * @return {@code true} when this caller owns the reservation
     */
    boolean reserve(UUID userId, String key, String endpoint, String requestHash);

    /**
     * Stores the response for a reservation owned by this caller.
     *
     * @param userId acting user id
     * @param key client supplied idempotency key
     * @param response completed response
     */
    void complete(UUID userId, String key, StoredResponse response);

    /**
     * Deletes an unfinished reservation so a retry can execute.
     *
     * @param userId acting user id
     * @param key client supplied idempotency key
     */
    void release(UUID userId, String key);

    /**
     * Stored response record.
     *
     * @param endpoint request endpoint the key was first used for
     * @param requestHash hash of the original request body
     * @param status HTTP status of the original response
     * @param body serialized original response body
     */
    record StoredResponse(String endpoint, String requestHash, int status, String body) {
    }
}
