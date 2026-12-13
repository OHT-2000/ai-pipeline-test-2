package com.marketplace.platform.domain;

/**
 * Cheap reachability probe for the primary database (FR-102).
 */
public interface DatabaseHealthPort {

    /**
     * Checks that the database answers a trivial query.
     *
     * @return {@code true} when the database is reachable
     */
    boolean isReachable();
}
