package com.marketplace.identity.domain;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Result;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Password policy from RULE-302.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "password123!", "password1234", "qwerty123456", "letmein12345", "welcome12345",
            "admin1234567", "iloveyou1234", "monkey123456", "dragon123456", "football1234",
            "baseball1234", "sunshine1234", "princess1234", "superman1234", "trustno1234",
            "passw0rd1234", "changeme1234", "secret123456", "abc123456789", "1234567890ab");

    private PasswordPolicy() {
    }

    /**
     * Validates a candidate password against RULE-302.
     *
     * @param password candidate plaintext, never logged
     * @param email account email used to reject the local part
     * @return empty result when valid, otherwise a weak-password error
     */
    public static Result<Boolean> validate(String password, String email) {
        if (password == null || password.length() < MIN_LENGTH || password.length() > MAX_LENGTH) {
            return weak("must be between 12 and 128 characters");
        }
        if (characterClasses(password) < 3) {
            return weak("must contain at least three of lower-case, upper-case, digit and symbol");
        }
        String localPart = email == null ? "" : email.split("@", 2)[0];
        if (!localPart.isBlank() && password.equalsIgnoreCase(localPart)) {
            return weak("must not equal the email local part");
        }
        if (COMMON_PASSWORDS.contains(password.toLowerCase(Locale.ROOT))) {
            return weak("is too common");
        }
        return Result.ok(Boolean.TRUE);
    }

    private static int characterClasses(String password) {
        int classes = 0;
        if (password.chars().anyMatch(Character::isLowerCase)) {
            classes++;
        }
        if (password.chars().anyMatch(Character::isUpperCase)) {
            classes++;
        }
        if (password.chars().anyMatch(Character::isDigit)) {
            classes++;
        }
        if (password.chars().anyMatch(ch -> !Character.isLetterOrDigit(ch))) {
            classes++;
        }
        return classes;
    }

    private static Result<Boolean> weak(String message) {
        return Result.err(new DomainError(ErrorCode.MARKETPLACE_WEAK_PASSWORD, "Password policy violated",
                List.of(new FieldViolation("password", message))));
    }
}
