package com.marketplace.identity.infrastructure;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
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
        if (origin != null && !allowedOrigins.contains(origin)) {
            problems.write(request, response, DomainError.of(ErrorCode.MARKETPLACE_FORBIDDEN,
                    "Request origin is not allowed"));
            return;
        }
        chain.doFilter(request, response);
    }
}
