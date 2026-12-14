package com.marketplace.identity.infrastructure;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.identity.domain.Account;
import com.marketplace.identity.domain.AccountStatus;
import com.marketplace.identity.domain.IdentityRepository;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Validates bearer tokens and loads current account state (RULE-305, RULE-309).
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final JwtAccessTokenIssuer tokens;
    private final IdentityRepository repository;
    private final ProblemWriter problems;
    private final ClockPort clock;

    public JwtAuthenticationFilter(JwtAccessTokenIssuer tokens, IdentityRepository repository,
            ProblemWriter problems, ClockPort clock) {
        this.tokens = tokens;
        this.repository = repository;
        this.problems = problems;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/api/v1/auth/") || path.startsWith("/api/v1/health")
                || path.startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith(BEARER)) {
            chain.doFilter(request, response);
            return;
        }
        Optional<JwtAccessTokenIssuer.Claims> claims = tokens.validate(header.substring(BEARER.length()),
                clock.now());
        if (claims.isEmpty()) {
            problems.write(request, response, DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"));
            return;
        }
        Optional<Account> account = repository.findAccountById(claims.get().userId());
        if (account.isEmpty() || account.get().status() == AccountStatus.DELETED) {
            problems.write(request, response, DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"));
            return;
        }
        Account user = account.get();
        if (user.status() == AccountStatus.SUSPENDED) {
            problems.write(request, response, DomainError.of(ErrorCode.MARKETPLACE_ACCOUNT_SUSPENDED,
                    "Account is suspended"));
            return;
        }
        String path = request.getRequestURI();
        if (user.status() == AccountStatus.PENDING_DELETION
                && !path.equals("/api/v1/me/privacy/erasure/cancel")
                && !path.equals("/api/v1/auth/logout")) {
            problems.write(request, response, DomainError.of(ErrorCode.MARKETPLACE_ACCOUNT_PENDING_DELETION,
                    "Account is pending deletion"));
            return;
        }
        List<String> roles = effectiveRoles(user.id());
        CurrentUser principal = new CurrentUser(user.id(), user.email(), user.displayName(), roles, user.status());
        List<SimpleGrantedAuthority> authorities = roles.stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, authorities));
        chain.doFilter(request, response);
    }

    private List<String> effectiveRoles(java.util.UUID userId) {
        List<String> roles = new ArrayList<>();
        roles.add("USER");
        for (String role : repository.findRoles(userId)) {
            if (!roles.contains(role)) {
                roles.add(role);
            }
        }
        return List.copyOf(roles);
    }
}
