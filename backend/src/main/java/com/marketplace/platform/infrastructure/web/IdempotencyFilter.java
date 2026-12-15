package com.marketplace.platform.infrastructure.web;

import tools.jackson.databind.ObjectMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.IdempotencyStore;
import com.marketplace.platform.domain.IdempotencyStore.StoredResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StreamUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * Replay-protection filter for configured mutating endpoints (RULE-105, DB-026).
 *
 * <p>Disabled by default. When enabled, only requests matching {@code marketplace.idempotency.paths}
 * require a key; an empty path list enforces nothing. A feature that needs idempotency enables the
 * filter and supplies an authenticated actor id under the {@code marketplace.actorId} request
 * attribute.
 */
@Component
@ConditionalOnProperty(prefix = "marketplace.idempotency", name = "enabled", havingValue = "true")
@Order(-90)
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String HEADER_NAME = "Idempotency-Key";
    public static final String ACTOR_ATTRIBUTE = "marketplace.actorId";

    private static final Set<String> MUTATING_METHODS = Set.of("POST", "PUT", "PATCH");
    private static final UUID ANONYMOUS_ACTOR = new UUID(0L, 0L);
    private static final int MAX_KEY_LENGTH = 64;

    private final IdempotencyStore store;
    private final ProblemDetailsFactory problems;
    private final ObjectMapper objectMapper;
    private final List<String> paths;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public IdempotencyFilter(IdempotencyStore store, ProblemDetailsFactory problems, ObjectMapper objectMapper,
            @Value("${marketplace.idempotency.paths:}") String paths) {
        this.store = store;
        this.problems = problems;
        this.objectMapper = objectMapper;
        this.paths = Arrays.stream(paths.split(","))
                .map(String::trim)
                .filter(path -> !path.isEmpty())
                .toList();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!MUTATING_METHODS.contains(request.getMethod()) || paths.isEmpty()) {
            return true;
        }
        String uri = request.getRequestURI();
        return paths.stream().noneMatch(pattern -> pathMatcher.match(pattern, uri));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = request.getHeader(HEADER_NAME);
        if (key == null || key.isBlank()) {
            writeProblem(request, response, DomainError.of(ErrorCode.MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED,
                    "Idempotency-Key header is required"));
            return;
        }
        if (!isValidKey(key)) {
            writeProblem(request, response, DomainError.validation("Idempotency-Key is invalid",
                    List.of(new FieldViolation(HEADER_NAME, "must be a UUID with at most 64 characters"))));
            return;
        }

        CachedBodyRequest cached = new CachedBodyRequest(request);
        String requestHash = sha256(cached.body());
        UUID actor = actorId(request);
        String endpoint = request.getRequestURI();

        if (!store.reserve(actor, key, endpoint, requestHash)) {
            Optional<StoredResponse> existing = store.find(actor, key);
            if (existing.isPresent()) {
                replay(request, response, existing.get(), endpoint, requestHash);
            } else {
                writeProblem(request, response, DomainError.of(ErrorCode.MARKETPLACE_IDEMPOTENCY_CONFLICT,
                        "A request with this Idempotency-Key is already in progress"));
            }
            return;
        }

        ContentCachingResponseWrapper wrapper = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(cached, wrapper);
            if (wrapper.getStatus() < 500) {
                String body = new String(wrapper.getContentAsByteArray(), StandardCharsets.UTF_8);
                store.complete(actor, key, new StoredResponse(endpoint, requestHash, wrapper.getStatus(), body));
            } else {
                store.release(actor, key);
            }
            wrapper.copyBodyToResponse();
        } catch (ServletException | IOException | RuntimeException ex) {
            store.release(actor, key);
            throw ex;
        }
    }

    private void replay(HttpServletRequest request, HttpServletResponse response, StoredResponse stored,
            String endpoint, String requestHash) throws IOException {
        if (stored.endpoint() != null && !stored.endpoint().equals(endpoint)) {
            writeProblem(request, response, DomainError.of(ErrorCode.MARKETPLACE_IDEMPOTENCY_CONFLICT,
                    "The same Idempotency-Key was used for a different request"));
            return;
        }
        if (!stored.requestHash().equals(requestHash)) {
            writeProblem(request, response, DomainError.of(ErrorCode.MARKETPLACE_IDEMPOTENCY_CONFLICT,
                    "The same Idempotency-Key was used with a different request body"));
            return;
        }
        response.setStatus(stored.status());
        response.setContentType(stored.status() >= 400 ? "application/problem+json" : "application/json");
        response.getWriter().write(stored.body() == null ? "" : stored.body());
    }

    private void writeProblem(HttpServletRequest request, HttpServletResponse response, DomainError error)
            throws IOException {
        ResponseEntity<ProblemDetail> entity = problems.response(error, request);
        response.setStatus(error.status());
        response.setContentType("application/problem+json");
        objectMapper.writeValue(response.getOutputStream(), entity.getBody());
    }

    private static boolean isValidKey(String key) {
        if (key.length() > MAX_KEY_LENGTH) {
            return false;
        }
        try {
            UUID.fromString(key);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static UUID actorId(HttpServletRequest request) {
        Object actor = request.getAttribute(ACTOR_ATTRIBUTE);
        return actor instanceof UUID id ? id : ANONYMOUS_ACTOR;
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required", ex);
        }
    }

    /**
     * Buffers the request body so it can be hashed before the handler runs.
     */
    private static final class CachedBodyRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        private CachedBodyRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.body = StreamUtils.copyToByteArray(request.getInputStream());
        }

        private byte[] body() {
            return body.clone();
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream source = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return source.read();
                }

                @Override
                public boolean isFinished() {
                    return source.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                    throw new UnsupportedOperationException("Asynchronous reads are not supported");
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
