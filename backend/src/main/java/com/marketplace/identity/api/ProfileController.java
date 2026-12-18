package com.marketplace.identity.api;

import com.marketplace.identity.application.IdentityService;
import com.marketplace.identity.application.ProfilePatch;
import com.marketplace.identity.application.ProfileView;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated owner profile endpoints from contracts/api-v1.md §3.
 */
@RestController
@RequestMapping("/api/v1/me")
public class ProfileController {

    private final IdentityService identity;
    private final ProblemDetailsFactory problems;

    public ProfileController(IdentityService identity, ProblemDetailsFactory problems) {
        this.identity = identity;
        this.problems = problems;
    }

    @GetMapping
    public ResponseEntity<?> profile(@AuthenticationPrincipal CurrentUser user, HttpServletRequest request) {
        if (user == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<ProfileView> result = identity.profile(user.id());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.ok(AuthViews.Profile.from(result.successValue().orElseThrow()));
    }

    @PatchMapping
    public ResponseEntity<?> update(@AuthenticationPrincipal CurrentUser user,
            @RequestBody AuthRequests.ProfilePatch body, HttpServletRequest request) {
        if (user == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<ProfileView> result = identity.updateProfile(user.id(), new ProfilePatch(
                body.displayName(), body.phone(), body.city(), body.contactSharingEnabled(),
                body.marketingOptIn()));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.ok(AuthViews.Profile.from(result.successValue().orElseThrow()));
    }

    @PostMapping("/privacy/erasure/cancel")
    public ResponseEntity<?> cancelDeletion(@AuthenticationPrincipal CurrentUser user,
            HttpServletRequest request) {
        if (user == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<String> result = identity.cancelDeletion(user.id());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.ok(Map.of("status", result.successValue().orElseThrow()));
    }

    @PutMapping("/password")
    public ResponseEntity<?> changePassword(@AuthenticationPrincipal CurrentUser user,
            @RequestBody AuthRequests.PasswordChange body, HttpServletRequest request) {
        if (user == null) {
            return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<Boolean> result = identity.changePassword(user.id(), body.currentPassword(), body.newPassword());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.noContent().build();
    }
}
