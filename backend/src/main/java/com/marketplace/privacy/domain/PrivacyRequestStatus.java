package com.marketplace.privacy.domain;

/**
 * Privacy request lifecycle states (RULE-1302, RULE-1303, RULE-1304).
 */
public enum PrivacyRequestStatus {
    REQUESTED,
    DEFERRED,
    COMPLETED,
    CANCELLED;

    /**
     * Reports whether the request still blocks a new request of the same type.
     *
     * @return true for REQUESTED and DEFERRED
     */
    public boolean isOpen() {
        return this == REQUESTED || this == DEFERRED;
    }
}
