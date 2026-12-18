package com.marketplace.identity.api;

import com.marketplace.identity.application.AuthSession;
import com.marketplace.identity.application.ClientContext;
import com.marketplace.identity.application.IdentityService;
import com.marketplace.identity.application.LoginCommand;
import com.marketplace.identity.application.PrivacyStatusPort;
import com.marketplace.identity.application.RegistrationCommand;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication endpoints from contracts/api-v1.md §3.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final IdentityService identity;
    private final AuthCookies cookies;
    private final ProblemDetailsFactory problems;
    private final PrivacyStatusPort privacyStatus;

    public AuthController(IdentityService identity, AuthCookies cookies, ProblemDetailsFactory problems,
            PrivacyStatusPort privacyStatus) {
        this.identity = identity;
        this.cookies = cookies;
        this.problems = problems;
        this.privacyStatus = privacyStatus;
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody AuthRequests.Register body, HttpServletRequest request,
            HttpServletResponse response) {
        Result<AuthSession> result = identity.register(new RegistrationCommand(
                body.email(), body.password(), body.displayName(), body.phone(), body.city(),
                Boolean.TRUE.equals(body.acceptedTerms()), Boolean.TRUE.equals(body.acceptedPrivacy()),
                body.marketingOptIn(), body.termsVersion(), body.privacyVersion()), client(request));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        AuthSession session = result.successValue().orElseThrow();
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.refresh(session.refreshToken()).toString());
        return ResponseEntity.status(201).body(new AuthViews.Registered(
                AuthViews.User.from(session.user()), session.accessToken()));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody AuthRequests.Login body, HttpServletRequest request,
            HttpServletResponse response) {
        Result<AuthSession> result = identity.login(new LoginCommand(body.email(), body.password()),
                client(request));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        AuthSession session = result.successValue().orElseThrow();
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.refresh(session.refreshToken()).toString());
        return ResponseEntity.ok(new AuthViews.LoggedIn(AuthViews.User.from(session.user()),
                session.accessToken(), session.expiresInSeconds(),
                privacyStatus.latestErasure(session.user().id()).orElse(null)));
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest request, HttpServletResponse response) {
        Result<AuthSession> result = identity.refresh(refreshCookie(request));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        AuthSession session = result.successValue().orElseThrow();
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.refresh(session.refreshToken()).toString());
        return ResponseEntity.ok(new AuthViews.Refreshed(session.accessToken(), session.expiresInSeconds()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        identity.logout(refreshCookie(request));
        response.addHeader(HttpHeaders.SET_COOKIE, cookies.clear().toString());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password-reset/request")
    public ResponseEntity<?> requestReset(@RequestBody AuthRequests.ResetRequest body,
            HttpServletRequest request) {
        Result<?> result = identity.requestPasswordReset(body.email());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(202).body(result.successValue().orElseThrow());
    }

    @PostMapping("/password-reset/confirm")
    public ResponseEntity<?> confirmReset(@RequestBody AuthRequests.ResetConfirm body,
            HttpServletRequest request) {
        Result<Boolean> result = identity.confirmPasswordReset(body.token(), body.newPassword());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.noContent().build();
    }

    private static ClientContext client(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Real-IP");
        String ip = isTrustedProxy(remote) && forwarded != null && !forwarded.isBlank()
                ? forwarded : remote;
        return new ClientContext(ip, request.getHeader(HttpHeaders.USER_AGENT));
    }

    private static boolean isTrustedProxy(String address) {
        if (address == null) {
            return false;
        }
        if (address.equals("127.0.0.1") || address.equals("::1") || address.startsWith("fc")
                || address.startsWith("fe80:")) {
            return true;
        }
        String[] parts = address.split("\\.");
        if (parts.length != 4) {
            return false;
        }
        try {
            int first = Integer.parseInt(parts[0]);
            int second = Integer.parseInt(parts[1]);
            return first == 10 || (first == 172 && second >= 16 && second <= 31)
                    || (first == 192 && second == 168);
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static String refreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (AuthCookies.NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
