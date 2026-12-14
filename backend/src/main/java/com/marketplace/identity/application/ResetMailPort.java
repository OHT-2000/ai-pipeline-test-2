package com.marketplace.identity.application;

/**
 * Delivers password-reset instructions without exposing whether an account exists.
 */
public interface ResetMailPort {

    void passwordReset(String email, String token);
}
