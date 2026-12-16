package com.marketplace.trust.domain;

/**
 * Moderation actions recorded in the immutable action log (DB-020).
 */
public enum ModerationActionType {
    HIDE_LISTING, RESTORE_LISTING, SUSPEND_USER, UNSUSPEND_USER, RESOLVE_REPORT, DELETE_COMMENT
}
