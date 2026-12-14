package com.marketplace.identity.domain;

/**
 * Password hashing port; the adapter must use Argon2id (RULE-303).
 */
public interface PasswordHasher {

    String hash(String password);

    boolean matches(String password, String hash);
}
