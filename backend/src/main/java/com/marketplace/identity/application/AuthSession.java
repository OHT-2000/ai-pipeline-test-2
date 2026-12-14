package com.marketplace.identity.application;

/**
 * Successful authentication result.
 *
 * @param user safe user summary
 * @param accessToken signed JWT
 * @param refreshToken opaque refresh token for the cookie
 * @param expiresInSeconds access-token lifetime
 */
public record AuthSession(
        UserSummary user,
        String accessToken,
        String refreshToken,
        int expiresInSeconds) {
}
