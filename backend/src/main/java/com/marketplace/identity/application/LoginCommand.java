package com.marketplace.identity.application;

/**
 * Login input (FR-303).
 *
 * @param email email address
 * @param password plaintext password, never logged
 */
public record LoginCommand(String email, String password) {
}
