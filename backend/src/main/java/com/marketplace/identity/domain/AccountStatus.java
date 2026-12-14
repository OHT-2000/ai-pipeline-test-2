package com.marketplace.identity.domain;

/**
 * Account lifecycle states that gate authentication (RULE-309).
 */
public enum AccountStatus {
    ACTIVE,
    SUSPENDED,
    PENDING_DELETION,
    DELETED
}
