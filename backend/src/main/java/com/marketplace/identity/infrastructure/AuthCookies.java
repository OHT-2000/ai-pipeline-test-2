package com.marketplace.identity.infrastructure;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Builds the refresh cookie (ADR-004, AC-023).
 */
@Component
public class AuthCookies {

    public static final String NAME = "marketplace_refresh";
    public static final String PATH = "/api/v1/auth";

    private final boolean secure;

    public AuthCookies(@Value("${marketplace.cookies.secure:true}") boolean secure) {
        this.secure = secure;
    }

    public ResponseCookie refresh(String token) {
        return ResponseCookie.from(NAME, token)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path(PATH)
                .maxAge(Duration.ofDays(14))
                .build();
    }

    public ResponseCookie clear() {
        return ResponseCookie.from(NAME, "")
                .httpOnly(true)
                .secure(secure)
                .sameSite("Lax")
                .path(PATH)
                .maxAge(Duration.ZERO)
                .build();
    }
}
