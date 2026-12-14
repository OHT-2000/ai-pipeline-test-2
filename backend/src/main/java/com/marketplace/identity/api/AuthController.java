package com.marketplace.identity.api;

import com.marketplace.identity.application.AuthSession;
import com.marketplace.identity.application.ClientContext;
import com.marketplace.identity.application.IdentityService;
import com.marketplace.identity.application.LoginCommand;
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

    public AuthController(IdentityService identity, AuthCookies cookies, ProblemDetailsFactory problems) {
        this.identity = identity;
        this.cookies = cookies;
        this.problems = problems;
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
                session.accessToken(), session.expiresInSeconds()));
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
        String forwarded = request.getHeader("X-Real-IP");
        String ip = forwarded == null || forwarded.isBlank() ? request.getRemoteAddr() : forwarded;
        return new ClientContext(ip, request.getHeader(HttpHeaders.USER_AGENT));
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
