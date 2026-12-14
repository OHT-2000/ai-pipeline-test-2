package com.marketplace.identity.infrastructure;

import com.marketplace.identity.domain.PasswordHasher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Argon2id password adapter (RULE-303).
 */
@Component
public class Argon2PasswordHasher implements PasswordHasher {

    private final PasswordEncoder encoder;

    public Argon2PasswordHasher(PasswordEncoder encoder) {
        this.encoder = encoder;
    }

    @Override
    public String hash(String password) {
        return encoder.encode(password);
    }

    @Override
    public boolean matches(String password, String hash) {
        return hash != null && encoder.matches(password, hash);
    }
}
