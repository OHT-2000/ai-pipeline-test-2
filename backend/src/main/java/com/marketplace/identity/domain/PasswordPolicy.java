package com.marketplace.identity.domain;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Result;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Password policy from RULE-302.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_LENGTH = 128;

    private static final Set<String> COMMON_PASSWORDS = loadCommonPasswords();
    private static final Set<String> COMMON_VARIANTS = Set.of(
            "password12345!", "password1234!", "password123456", "password123456!",
            "qwerty123456!", "letmein12345!", "welcome12345!", "admin1234567!",
            "changeme12345", "iloveyou12345");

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
        String normalized = password.toLowerCase(Locale.ROOT);
        if (COMMON_PASSWORDS.contains(normalized) || COMMON_VARIANTS.contains(normalized)) {
            return weak("is too common");
        }
        return Result.ok(Boolean.TRUE);
    }

    private static Set<String> loadCommonPasswords() {
        try (InputStream input = PasswordPolicy.class.getResourceAsStream("/common-passwords.txt")) {
            if (input == null) {
                throw new IllegalStateException("common-passwords.txt is missing");
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(input, StandardCharsets.UTF_8))) {
                return reader.lines()
                        .map(String::trim)
                        .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                        .map(line -> line.toLowerCase(Locale.ROOT))
                        .collect(Collectors.toUnmodifiableSet());
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot load common-passwords.txt", ex);
        }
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
