package com.marketplace.trust.domain;

/**
 * Report lifecycle (RULE-1005): resolved reports cannot be reopened.
 */
public enum ReportStatus {
    OPEN, ACTIONED, DISMISSED
}
