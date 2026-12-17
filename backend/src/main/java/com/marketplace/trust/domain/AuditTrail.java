package com.marketplace.trust.domain;

/**
 * Append-only audit port (RULE-1004, RULE-405).
 */
public interface AuditTrail {

    /**
     * Appends one audit row.
     *
     * @param entry audit entry
     */
    void append(AuditEntry entry);
}
