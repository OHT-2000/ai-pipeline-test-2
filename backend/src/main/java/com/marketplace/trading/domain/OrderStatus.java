package com.marketplace.trading.domain;

/** Order lifecycle states (RULE-807, FEAT-008). */
public enum OrderStatus {
    AWAITING_PAYMENT,
    PAID,
    COMPLETED,
    CANCELLED,
    EXPIRED
}
