package com.marketplace.identity.infrastructure;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Origin check for cookie-authenticated auth writes (ADR-004).
 */
@Component
public class OriginCheckFilter extends OncePerRequestFilter {

    private final Set<String> allowedOrigins;
    private final ProblemWriter problems;

    public OriginCheckFilter(@Value("${marketplace.auth.allowed-origins:http://localhost:5173}") String origins,
            ProblemWriter problems) {
        this.allowedOrigins = Arrays.stream(origins.split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).collect(Collectors.toUnmodifiableSet());
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !(path.equals("/api/v1/auth/refresh") || path.equals("/api/v1/auth/logout"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String origin = request.getHeader("Origin");
        if (origin != null && !allowedOrigins.contains(origin) && !isSameOrigin(request, origin)) {
            problems.write(request, response, DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN,
                    "Request origin is not allowed"));
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean isSameOrigin(HttpServletRequest request, String origin) {
        try {
            URI parsed = URI.create(origin);
            String forwardedProto = first(request.getHeader("X-Forwarded-Proto"));
            String forwardedHost = first(request.getHeader("X-Forwarded-Host"));
            String scheme = forwardedProto == null ? request.getScheme() : forwardedProto;
            String host = forwardedHost == null ? request.getHeader("Host") : forwardedHost;
            return parsed.getScheme() != null && parsed.getHost() != null && host != null
                    && parsed.getScheme().equalsIgnoreCase(scheme)
                    && (parsed.getHost() + portSuffix(parsed.getPort()))
                            .equalsIgnoreCase(host);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static String first(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        int comma = value.indexOf(',');
        return (comma < 0 ? value : value.substring(0, comma)).trim();
    }

    private static String portSuffix(int port) {
        return port < 0 || port == 80 || port == 443 ? "" : ":" + port;
    }
}
