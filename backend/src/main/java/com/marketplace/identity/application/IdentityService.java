package com.marketplace.identity.application;

import com.marketplace.identity.domain.Account;
import com.marketplace.identity.domain.AccountStatus;
import com.marketplace.identity.domain.Consent;
import com.marketplace.identity.domain.ConsentType;
import com.marketplace.identity.domain.IdentityRepository;
import com.marketplace.identity.domain.PasswordHasher;
import com.marketplace.identity.domain.PasswordPolicy;
import com.marketplace.identity.domain.RefreshToken;
import com.marketplace.identity.domain.ResetToken;
import com.marketplace.identity.domain.SecureTokens;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.observability.MetricName;
import com.marketplace.platform.observability.MetricRecorder;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Identity use cases: registration, login, refresh, logout, reset, profile and password.
 */
@Service
public class IdentityService {

    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final Duration REGISTRATION_WINDOW = Duration.ofHours(1);
    private static final Duration RESET_WINDOW = Duration.ofHours(1);
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    private static final Duration REFRESH_TTL = Duration.ofDays(14);
    private static final Duration RESET_TTL = Duration.ofHours(1);
    private static final int MAX_LOGIN_FAILURES = 5;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9][0-9 ()-]{5,19}$");
    private static final String RESET_MESSAGE =
            "If an account exists for this email, a password reset link has been sent.";

    private final IdentityRepository repository;
    private final PasswordHasher passwordHasher;
    private final String dummyPasswordHash;
    private final AccessTokenIssuer tokens;
    private final AuthRateLimitPort rateLimiter;
    private final ResetMailPort mail;
    private final ClockPort clock;
    private final MetricRecorder metrics;

    public IdentityService(IdentityRepository repository, PasswordHasher passwordHasher,
            AccessTokenIssuer tokens, AuthRateLimitPort rateLimiter, ResetMailPort mail, ClockPort clock,
            MetricRecorder metrics) {
        this.repository = repository;
        this.passwordHasher = passwordHasher;
        this.dummyPasswordHash = passwordHasher.hash("dummy-password-never-used");
        this.tokens = tokens;
        this.rateLimiter = rateLimiter;
        this.mail = mail;
        this.clock = clock;
        this.metrics = metrics;
    }

    /**
     * Registers a new account and grants SELLER (FR-301, FR-313).
     *
     * @param command registration input
     * @param client request context
     * @return authenticated session or a business error
     */
    @Transactional
    public Result<AuthSession> register(RegistrationCommand command, ClientContext client) {
        Instant now = clock.now();
        String email = normalizeEmail(command.email());
        Optional<DomainError> emailError = validateEmail(email);
        if (emailError.isPresent()) {
            return Result.err(emailError.get());
        }
        Result<Boolean> policy = PasswordPolicy.validate(command.password(), email);
        if (!policy.isOk()) {
            return Result.err(policy.failure().orElseThrow());
        }
        if (!command.acceptedTerms() || !command.acceptedPrivacy()) {
            return Result.err(new DomainError(ErrorCode.MARKETPLACE_CONSENT_REQUIRED,
                    "Terms and privacy consent are required",
                    List.of(new FieldViolation("acceptedTerms", "must be accepted"),
                            new FieldViolation("acceptedPrivacy", "must be accepted"))));
        }
        if (blank(command.termsVersion()) || blank(command.privacyVersion())) {
            return Result.err(validation("termsVersion and privacyVersion are required",
                    "termsVersion", "must identify the accepted document version"));
        }
        if (command.termsVersion().length() > 20 || command.privacyVersion().length() > 20) {
            return Result.err(validation("Document versions are too long",
                    "termsVersion", "must be at most 20 characters"));
        }
        Optional<Long> limited = rateLimiter.check("register-ip:" + clientKey(client),
                5, REGISTRATION_WINDOW);
        if (limited.isPresent()) {
            return Result.err(rateLimited(limited.get()));
        }
        if (repository.findAccountByEmail(email).isPresent()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_EMAIL_TAKEN, "Email is already registered"));
        }
        String displayName = trim(command.displayName());
        if (displayName.isEmpty() || displayName.length() > 80) {
            return Result.err(validation("Display name is invalid",
                    "displayName", "must be between 1 and 80 characters"));
        }
        String phone = emptyToNull(trim(command.phone()));
        String city = emptyToNull(trim(command.city()));
        Optional<DomainError> profileError = validateOptionalProfile(phone, city);
        if (profileError.isPresent()) {
            return Result.err(profileError.get());
        }
        try {
            UUID userId = repository.insertAccount(email, passwordHasher.hash(command.password()),
                    displayName, phone, city, now);
            repository.addRole(userId, "SELLER", now);
            repository.insertConsent(userId, ConsentType.TERMS, command.termsVersion(), now, null, "WEB");
            repository.insertConsent(userId, ConsentType.PRIVACY, command.privacyVersion(), now, null, "WEB");
            if (Boolean.TRUE.equals(command.marketingOptIn())) {
                repository.insertConsent(userId, ConsentType.MARKETING, command.privacyVersion(), now, null, "WEB");
            }
            Account account = repository.findAccountById(userId).orElseThrow();
            repository.recordLoginAttempt(userId, SecureTokens.sha256Hex(email), clientKey(client), true, now);
            metrics.increment(MetricName.REGISTRATIONS_TOTAL);
            return Result.ok(issueSession(account, now));
        } catch (DuplicateKeyException ex) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_EMAIL_TAKEN, "Email is already registered"));
        }
    }

    /**
     * Authenticates credentials and starts a refresh-token family (FR-303).
     *
     * @param command login input
     * @param client request context
     * @return authenticated session or a business error
     */
    @Transactional
    public Result<AuthSession> login(LoginCommand command, ClientContext client) {
        Instant now = clock.now();
        String email = normalizeEmail(command.email());
        String emailHash = SecureTokens.sha256Hex(email);
        String ipHash = clientKey(client);
        Optional<Long> ipLimited = rateLimiter.check("login-ip:" + ipHash, 10, LOGIN_WINDOW);
        if (ipLimited.isPresent()) {
            return Result.err(rateLimited(ipLimited.get()));
        }
        Optional<DomainError> locked = lockoutError(emailHash, now);
        if (locked.isPresent()) {
            return Result.err(locked.get());
        }
        Optional<Long> accountLimited = rateLimiter.check("login-account:" + emailHash, 5, LOGIN_WINDOW);
        if (accountLimited.isPresent()) {
            return Result.err(rateLimited(accountLimited.get()));
        }
        Optional<Account> found = repository.findAccountByEmail(email);
        if (found.isEmpty()) {
            passwordHasher.matches(command.password(), dummyPasswordHash);
            repository.recordLoginAttempt(null, emailHash, ipHash, false, now);
            return Result.err(invalidCredentials());
        }
        Account account = found.get();
        if (account.status() == AccountStatus.DELETED) {
            passwordHasher.matches(command.password(), dummyPasswordHash);
            repository.recordLoginAttempt(account.id(), emailHash, ipHash, false, now);
            return Result.err(invalidCredentials());
        }
        if (command.password() == null || !passwordHasher.matches(command.password(), account.passwordHash())) {
            repository.recordLoginAttempt(account.id(), emailHash, ipHash, false, now);
            return Result.err(invalidCredentials());
        }
        if (account.status() == AccountStatus.SUSPENDED) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_ACCOUNT_SUSPENDED, "Account is suspended"));
        }
        repository.recordLoginAttempt(account.id(), emailHash, ipHash, true, now);
        repository.updateLastLogin(account.id(), now);
        return Result.ok(issueSession(account, now));
    }

    /**
     * Rotates a refresh token (FR-304).
     *
     * @param rawToken cookie value
     * @return rotated session or a business error
     */
    @Transactional
    public Result<AuthSession> refresh(String rawToken) {
        Instant now = clock.now();
        if (blank(rawToken)) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_REFRESH_TOKEN,
                    "Refresh token is missing or invalid"));
        }
        Optional<RefreshToken> found = repository.findRefreshToken(SecureTokens.sha256(rawToken));
        if (found.isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_REFRESH_TOKEN,
                    "Refresh token is missing or invalid"));
        }
        RefreshToken current = found.get();
        if (current.revokedAt() != null || current.replacedById() != null) {
            repository.revokeFamily(current.familyId(), now);
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_REFRESH_TOKEN,
                    "Refresh token has already been used"));
        }
        if (!current.expiresAt().isAfter(now)) {
            repository.revokeRefreshToken(current.id(), now);
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_REFRESH_TOKEN,
                    "Refresh token has expired"));
        }
        Optional<Account> foundAccount = repository.findAccountById(current.userId());
        if (foundAccount.isEmpty() || foundAccount.get().status() == AccountStatus.DELETED) {
            repository.revokeFamily(current.familyId(), now);
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_REFRESH_TOKEN,
                    "Refresh token is missing or invalid"));
        }
        Account account = foundAccount.get();
        if (account.status() == AccountStatus.SUSPENDED) {
            repository.revokeFamily(current.familyId(), now);
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_ACCOUNT_SUSPENDED, "Account is suspended"));
        }
        if (account.status() == AccountStatus.PENDING_DELETION) {
            repository.revokeFamily(current.familyId(), now);
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_ACCOUNT_PENDING_DELETION,
                    "Account is pending deletion"));
        }
        String raw = SecureTokens.opaqueToken();
        UUID nextId = UUID.randomUUID();
        repository.insertRefreshToken(nextId, account.id(), current.familyId(), SecureTokens.sha256(raw),
                now, now.plus(REFRESH_TTL));
        if (!repository.consumeRefreshToken(current.id(), nextId, now)) {
            repository.deleteRefreshToken(nextId);
            repository.revokeFamily(current.familyId(), now);
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_REFRESH_TOKEN,
                    "Refresh token has already been used"));
        }
        List<String> roles = effectiveRoles(account.id());
        String accessToken = tokens.issue(account.id(), roles, account.version(), now);
        return Result.ok(new AuthSession(toSummary(account, roles), accessToken, raw,
                (int) tokens.ttlSeconds()));
    }

    /**
     * Revokes the presented token family (FR-305). Always succeeds.
     *
     * @param rawToken optional cookie value
     * @return success
     */
    @Transactional
    public Result<Boolean> logout(String rawToken) {
        if (!blank(rawToken)) {
            repository.findRefreshToken(SecureTokens.sha256(rawToken))
                    .ifPresent(token -> repository.revokeFamily(token.familyId(), clock.now()));
        }
        return Result.ok(Boolean.TRUE);
    }

    /**
     * Requests a password reset without revealing whether the account exists (FR-306).
     *
     * @param email submitted email
     * @return uniform response or a rate-limit error
     */
    @Transactional
    public Result<ResetRequestResult> requestPasswordReset(String email) {
        Instant now = clock.now();
        String normalized = normalizeEmail(email);
        Optional<Long> limited = rateLimiter.check("reset-account:" + SecureTokens.sha256Hex(normalized),
                3, RESET_WINDOW);
        if (limited.isPresent()) {
            return Result.err(rateLimited(limited.get()));
        }
        repository.findAccountByEmail(normalized)
                .filter(account -> account.status() == AccountStatus.ACTIVE)
                .ifPresent(account -> {
                    String raw = SecureTokens.opaqueToken();
                    repository.insertResetToken(UUID.randomUUID(), account.id(), SecureTokens.sha256(raw),
                            now.plus(RESET_TTL), now);
                    mail.passwordReset(normalized, raw);
                });
        return Result.ok(new ResetRequestResult(RESET_MESSAGE));
    }

    /**
     * Sets a new password from a single-use reset token (FR-306).
     *
     * @param rawToken submitted token
     * @param newPassword new password
     * @return success or a business error
     */
    @Transactional
    public Result<Boolean> confirmPasswordReset(String rawToken, String newPassword) {
        Instant now = clock.now();
        Optional<Long> limited = rateLimiter.check(
                "reset-confirm:" + SecureTokens.sha256Hex(String.valueOf(rawToken)), 5, RESET_WINDOW);
        if (limited.isPresent()) {
            return Result.err(rateLimited(limited.get()));
        }
        Optional<ResetToken> found = blank(rawToken)
                ? Optional.empty() : repository.findResetToken(SecureTokens.sha256(rawToken));
        if (found.isEmpty() || found.get().usedAt() != null || !found.get().expiresAt().isAfter(now)) {
            return Result.err(validation("Reset token is invalid or expired",
                    "token", "must be a valid, unused reset token"));
        }
        ResetToken reset = found.get();
        Optional<Account> account = repository.findAccountById(reset.userId());
        if (account.isEmpty() || account.get().status() != AccountStatus.ACTIVE) {
            return Result.err(validation("Reset token is invalid or expired",
                    "token", "must be a valid, unused reset token"));
        }
        Result<Boolean> policy = PasswordPolicy.validate(newPassword, account.get().email());
        if (!policy.isOk()) {
            return Result.err(policy.failure().orElseThrow());
        }
        if (!repository.claimResetToken(reset.id(), now)) {
            return Result.err(validation("Reset token is invalid or expired",
                    "token", "must be a valid, unused reset token"));
        }
        repository.consumeResetTokens(account.get().id(), now);
        repository.updatePasswordHash(account.get().id(), passwordHasher.hash(newPassword), now);
        repository.revokeAllRefreshTokens(account.get().id(), now);
        return Result.ok(Boolean.TRUE);
    }

    /**
     * Returns the authenticated owner's profile (FR-307).
     *
     * @param userId account id
     * @return profile or not-found
     */
    @Transactional(readOnly = true)
    public Result<ProfileView> profile(UUID userId) {
        return repository.findAccountById(userId)
                .map(account -> Result.ok(toProfile(account)))
                .orElseGet(() -> Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND,
                        "Account was not found")));
    }

    /**
     * Updates profile fields and contact-sharing consent (FR-307, FR-312, AC-028).
     *
     * @param userId account id
     * @param patch optional changes
     * @return updated profile or a validation error
     */
    @Transactional
    public Result<ProfileView> updateProfile(UUID userId, ProfilePatch patch) {
        Optional<Account> found = repository.findAccountById(userId);
        if (found.isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Account was not found"));
        }
        Account account = found.get();
        String displayName = patch.displayName() == null ? account.displayName() : trim(patch.displayName());
        String phone = patch.phone() == null ? account.phone() : emptyToNull(trim(patch.phone()));
        String city = patch.city() == null ? account.city() : emptyToNull(trim(patch.city()));
        if (displayName.isEmpty() || displayName.length() > 80) {
            return Result.err(validation("Display name is invalid",
                    "displayName", "must be between 1 and 80 characters"));
        }
        Optional<DomainError> profileError = validateOptionalProfile(phone, city);
        if (profileError.isPresent()) {
            return Result.err(profileError.get());
        }
        boolean sharing = patch.contactSharingEnabled() == null
                ? account.contactSharingEnabled() : patch.contactSharingEnabled();
        Instant now = clock.now();
        boolean changed = sharing != account.contactSharingEnabled();
        repository.updateProfile(userId, displayName, phone, city, sharing,
                changed ? now : account.contactSharingUpdatedAt(), now);
        if (changed) {
            if (sharing) {
                repository.insertConsent(userId, ConsentType.CONTACT_SHARING, "1.0", now, null, "WEB");
            } else {
                repository.revokeLatestConsent(userId, ConsentType.CONTACT_SHARING, now);
            }
            repository.insertAudit(userId, sharing ? "CONTACT_SHARING_ENABLED" : "CONTACT_SHARING_DISABLED",
                    "USER", userId, "{\"enabled\":" + sharing + "}", now);
        }
        if (patch.marketingOptIn() != null) {
            boolean active = repository.findConsents(userId).stream()
                    .anyMatch(consent -> consent.type() == ConsentType.MARKETING && consent.revokedAt() == null);
            if (patch.marketingOptIn() && !active) {
                repository.insertConsent(userId, ConsentType.MARKETING, "1.0", now, null, "WEB");
                repository.insertAudit(userId, "MARKETING_CONSENT_GRANTED", "USER", userId, "{}", now);
            } else if (!patch.marketingOptIn() && active) {
                repository.revokeLatestConsent(userId, ConsentType.MARKETING, now);
                repository.insertAudit(userId, "MARKETING_CONSENT_WITHDRAWN", "USER", userId, "{}", now);
            }
        }
        Account updated = repository.findAccountById(userId).orElseThrow();
        return Result.ok(toProfile(updated));
    }

    /**
     * Changes the password after verifying the current one (FR-308).
     *
     * @param userId account id
     * @param currentPassword current password
     * @param newPassword new password
     * @return success or a business error
     */
    @Transactional
    public Result<Boolean> changePassword(UUID userId, String currentPassword, String newPassword) {
        Optional<Account> found = repository.findAccountById(userId);
        if (found.isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Account was not found"));
        }
        Account account = found.get();
        if (currentPassword == null || !passwordHasher.matches(currentPassword, account.passwordHash())) {
            return Result.err(invalidCredentials());
        }
        Result<Boolean> policy = PasswordPolicy.validate(newPassword, account.email());
        if (!policy.isOk()) {
            return Result.err(policy.failure().orElseThrow());
        }
        Instant now = clock.now();
        repository.updatePasswordHash(userId, passwordHasher.hash(newPassword), now);
        repository.consumeResetTokens(userId, now);
        repository.revokeAllRefreshTokens(userId, now);
        return Result.ok(Boolean.TRUE);
    }

    /**
     * Cancels a pending erasure request (AC-205, RULE-309).
     *
     * @param userId authenticated account id
     * @return the resulting account status or a business error
     */
    @Transactional
    public Result<String> cancelDeletion(UUID userId) {
        Optional<Account> found = repository.findAccountById(userId);
        if (found.isEmpty()) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Account was not found"));
        }
        if (found.get().status() == AccountStatus.DELETED) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "A deleted account cannot be restored"));
        }
        if (found.get().status() != AccountStatus.PENDING_DELETION) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND,
                    "No erasure request is pending for this account"));
        }
        Instant now = clock.now();
        if (repository.hasOpenErasure(userId) && !repository.isErasureGraceOpen(userId, now)) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_INVALID_STATE_TRANSITION,
                    "The erasure grace period has ended"));
        }
        if (!repository.cancelDeletion(userId, now)) {
            return Result.err(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND,
                    "No erasure request is pending for this account"));
        }
        repository.cancelOpenPrivacyRequest(userId, now);
        repository.revokeAllRefreshTokens(userId, now);
        repository.invalidateSessionsBefore(userId, now);
        repository.insertAudit(userId, "ERASURE_CANCELLED", "USER", userId, "{}", now);
        return Result.ok(AccountStatus.ACTIVE.name());
    }

    private AuthSession issueSession(Account account, Instant now) {
        List<String> roles = effectiveRoles(account.id());
        String raw = SecureTokens.opaqueToken();
        UUID familyId = UUID.randomUUID();
        repository.insertRefreshToken(UUID.randomUUID(), account.id(), familyId, SecureTokens.sha256(raw),
                now, now.plus(REFRESH_TTL));
        String accessToken = tokens.issue(account.id(), roles, account.version(), now);
        return new AuthSession(toSummary(account, roles), accessToken, raw, (int) tokens.ttlSeconds());
    }

    private ProfileView toProfile(Account account) {
        List<ConsentSummary> consents = repository.findConsents(account.id()).stream()
                .map(this::toConsent)
                .toList();
        boolean sharing = account.contactSharingEnabled();
        return new ProfileView(account.id(), sharing ? account.email() : null, account.displayName(),
                sharing ? account.phone() : null, account.city(), sharing, effectiveRoles(account.id()),
                account.status().name(), account.createdAt(), consents);
    }

    private ConsentSummary toConsent(Consent consent) {
        return new ConsentSummary(consent.type().name(), consent.documentVersion(), consent.grantedAt(),
                consent.revokedAt());
    }

    private UserSummary toSummary(Account account, List<String> roles) {
        return new UserSummary(account.id(), account.email(), account.displayName(), roles,
                account.status().name());
    }

    private List<String> effectiveRoles(UUID userId) {
        List<String> roles = new ArrayList<>();
        roles.add("USER");
        for (String role : repository.findRoles(userId)) {
            if (!roles.contains(role)) {
                roles.add(role);
            }
        }
        return List.copyOf(roles);
    }

    private Optional<DomainError> lockoutError(String emailHash, Instant now) {
        Optional<Instant> lastFailure = repository.lastFailure(emailHash);
        if (lastFailure.isEmpty()) {
            return Optional.empty();
        }
        Instant last = lastFailure.get();
        boolean thresholdReached = repository.consecutiveFailures(emailHash, last.minus(LOGIN_WINDOW))
                >= MAX_LOGIN_FAILURES;
        if (thresholdReached && now.isBefore(last.plus(LOCK_DURATION))) {
            return Optional.of(DomainError.of(ErrorCode.MARKETPLACE_ACCOUNT_LOCKED,
                    "Too many failed logins; try again later"));
        }
        return Optional.empty();
    }

    private static Optional<DomainError> validateEmail(String email) {
        if (email.length() > 254 || !EMAIL.matcher(email).matches() || email.indexOf('@') != email.lastIndexOf('@')) {
            return Optional.of(validation("Email is invalid", "email", "must be a valid email address"));
        }
        return Optional.empty();
    }

    private static Optional<DomainError> validateOptionalProfile(String phone, String city) {
        if (phone != null && !phone.isBlank() && !PHONE.matcher(phone).matches()) {
            return Optional.of(validation("Phone is invalid", "phone", "must be a valid phone number"));
        }
        if (city != null && city.length() > 80) {
            return Optional.of(validation("City is invalid", "city", "must be at most 80 characters"));
        }
        return Optional.empty();
    }

    private static DomainError validation(String message, String field, String fieldMessage) {
        return new DomainError(ErrorCode.MARKETPLACE_VALIDATION_FAILED, message,
                List.of(new FieldViolation(field, fieldMessage)));
    }

    private static DomainError invalidCredentials() {
        return DomainError.of(ErrorCode.MARKETPLACE_INVALID_CREDENTIALS, "Invalid email or password");
    }

    private static DomainError rateLimited(long retryAfterSeconds) {
        return DomainError.of(ErrorCode.MARKETPLACE_RATE_LIMITED, "Too many requests",
                Map.of("retryAfterSeconds", retryAfterSeconds));
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static String clientKey(ClientContext client) {
        return SecureTokens.sha256Hex(client == null || client.ip() == null ? "unknown" : client.ip());
    }
}
