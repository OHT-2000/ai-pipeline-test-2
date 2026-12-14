package com.marketplace.identity.application;

/**
 * Uniform password-reset response body (RULE-307).
 *
 * @param message fixed response message
 */
public record ResetRequestResult(String message) {
}
