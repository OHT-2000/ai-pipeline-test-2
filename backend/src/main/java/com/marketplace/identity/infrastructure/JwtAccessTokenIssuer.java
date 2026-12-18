package com.marketplace.identity.infrastructure;

import com.marketplace.identity.application.AccessTokenIssuer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Issues and validates HS256 access tokens (RULE-305, ADR-004).
 */
@Component
public class JwtAccessTokenIssuer implements AccessTokenIssuer {

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() { };

    private final byte[] secret;
    private final long ttlSeconds;
    private final ObjectMapper objectMapper;

    public JwtAccessTokenIssuer(@Value("${marketplace.security.jwt-secret}") String secret,
            @Value("${marketplace.auth.access-token-ttl-seconds:900}") long ttlSeconds,
            ObjectMapper objectMapper) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
        this.objectMapper = objectMapper;
    }

    /**
     * Issues an access token.
     *
     * @param userId account id
     * @param roles effective roles
     * @param version account version
     * @param now issue time
     * @return signed compact JWT
     */
    @Override
    public String issue(UUID userId, List<String> roles, int version, Instant now) {
        Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
        Map<String, Object> claims = Map.of(
                "sub", userId.toString(),
                "jti", UUID.randomUUID().toString(),
                "iat", now.toEpochMilli() / 1000.0,
                "exp", now.plusSeconds(ttlSeconds).getEpochSecond(),
                "roles", roles,
                "ver", version);
        String encodedHeader = encodeJson(header);
        String encodedClaims = encodeJson(claims);
        String signingInput = encodedHeader + "." + encodedClaims;
        return signingInput + "." + encode(sign(signingInput));
    }

    /**
     * Validates a token and returns its claims when the signature and expiry are valid.
     *
     * @param token compact JWT
     * @param now current time
     * @return claims, or empty when invalid
     */
    public Optional<Claims> validate(String token, Instant now) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            return Optional.empty();
        }
        try {
            byte[] expected = sign(parts[0] + "." + parts[1]);
            byte[] actual = DECODER.decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) {
                return Optional.empty();
            }
            Map<String, Object> claims = objectMapper.readValue(DECODER.decode(parts[1]), MAP_TYPE);
            long expiresAt = ((Number) claims.get("exp")).longValue();
            if (expiresAt <= now.getEpochSecond()) {
                return Optional.empty();
            }
            double issuedSeconds = ((Number) claims.get("iat")).doubleValue();
            Instant issuedAt = Instant.ofEpochMilli(Math.round(issuedSeconds * 1000));
            UUID subject = UUID.fromString(String.valueOf(claims.get("sub")));
            @SuppressWarnings("unchecked")
            List<String> roles = ((List<Object>) claims.get("roles")).stream().map(String::valueOf).toList();
            int version = ((Number) claims.getOrDefault("ver", 0)).intValue();
            return Optional.of(new Claims(subject, roles, version, issuedAt));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    @Override
    public long ttlSeconds() {
        return ttlSeconds;
    }

    private String encodeJson(Map<String, Object> value) {
        try {
            return encode(objectMapper.writeValueAsBytes(value));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot serialize JWT", ex);
        }
    }

    private byte[] sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot sign JWT", ex);
        }
    }

    private static String encode(byte[] value) {
        return ENCODER.encodeToString(value);
    }

    /**
     * Validated access-token claims.
     *
     * @param userId subject
     * @param roles roles at issue time
     * @param version account version at issue time
     * @param issuedAt token issue time from {@code iat}
     */
    public record Claims(UUID userId, List<String> roles, int version, Instant issuedAt) {

        public Claims {
            roles = List.copyOf(roles);
        }
    }
}
