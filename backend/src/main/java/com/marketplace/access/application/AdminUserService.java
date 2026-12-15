package com.marketplace.access.application;

import com.marketplace.access.domain.AccessRepository;
import com.marketplace.access.domain.AdminRole;
import com.marketplace.access.domain.ManagedUser;
import com.marketplace.access.domain.UserQuery;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.identity.application.RoleCache;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User administration use cases (FR-402..FR-407, RULE-402).
 */
@Service
public class AdminUserService {

    private static final Set<String> ROLES = Set.of("USER", "SELLER", "MODERATOR", "ADMIN");
    private static final Set<String> STATUSES = Set.of("ACTIVE", "SUSPENDED", "PENDING_DELETION", "DELETED");

    private final AccessRepository repository;
    private final RoleCache roleCache;
    private final ClockPort clock;

    public AdminUserService(AccessRepository repository, RoleCache roleCache, ClockPort clock) {
        this.repository = repository;
        this.roleCache = roleCache;
        this.clock = clock;
    }

    /**
     * Lists users with search, role/status filters and pagination (FR-402).
     *
     * @param query optional email or display-name search
     * @param role optional role filter
     * @param status optional account status filter
     * @param page zero-based page
     * @param size page size
     * @return page of users or a validation/filter error
     */
    public Result<PageView<AdminUserView>> list(String query, String role, String status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            return Result.err(ErrorCode.MARKETPLACE_VALIDATION_FAILED,
                    "page must be zero or greater and size must be between 1 and 100");
        }
        if (role != null && !ROLES.contains(role)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_FILTER, "Unknown role filter");
        }
        if (status != null && !STATUSES.contains(status)) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_FILTER, "Unknown status filter");
        }
        String text = query == null ? null : query.trim();
        if (text != null && text.isEmpty()) {
            text = null;
        }
        if (text != null && text.length() > 100) {
            return Result.err(ErrorCode.MARKETPLACE_VALIDATION_FAILED, "query must be 100 characters or fewer");
        }
        UserQuery filters = new UserQuery(text, role, status, page, size);
        List<AdminUserView> content = repository.findUsers(filters).stream().map(this::view).toList();
        long total = repository.countUsers(filters);
        int totalPages = total == 0 ? 0 : (int) ((total + size - 1) / size);
        return Result.ok(new PageView<>(content, page, size, total, totalPages));
    }

    /**
     * Grants MODERATOR or ADMIN idempotently and writes one audit row on a real change (FR-403,
     * FR-406, FR-407).
     *
     * @param actor authenticated admin
     * @param targetId target account
     * @param role requested role
     * @param correlationId request correlation id
     * @return updated user or a business error
     */
    @Transactional
    public Result<AdminUserView> grant(CurrentUser actor, UUID targetId, String role, String correlationId) {
        Result<AdminRole> requested = adminRole(role);
        if (requested.isOk() && actor.id().equals(targetId)) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_ROLE_CHANGE, "You cannot change your own role");
        }
        if (!requested.isOk()) {
            return Result.err(requested.failure().orElseThrow());
        }
        Optional<ManagedUser> target = repository.findUser(targetId);
        if (target.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "User not found");
        }
        String roleName = requested.successValue().orElseThrow().name();
        if (repository.hasRole(targetId, roleName)) {
            return Result.ok(view(target.orElseThrow()));
        }
        Instant now = clock.now();
        repository.insertRole(targetId, roleName, actor.id(), now);
        repository.insertAudit(actor.id(), String.join(",", actor.roles()), "ROLE_GRANTED", "USER", targetId,
                "{\"role\":\"" + roleName + "\"}", correlationId, now);
        roleCache.invalidate(targetId);
        return Result.ok(view(repository.findUser(targetId).orElseThrow()));
    }

    /**
     * Revokes MODERATOR or ADMIN, protecting the last active admin and the actor's own role
     * (FR-404, FR-405).
     *
     * @param actor authenticated admin
     * @param targetId target account
     * @param role requested role
     * @param correlationId request correlation id
     * @return updated user or a business error
     */
    @Transactional
    public Result<AdminUserView> revoke(CurrentUser actor, UUID targetId, String role, String correlationId) {
        Result<AdminRole> requested = adminRole(role);
        if (requested.isOk() && actor.id().equals(targetId)) {
            return Result.err(ErrorCode.MARKETPLACE_SELF_ROLE_CHANGE, "You cannot change your own role");
        }
        if (!requested.isOk()) {
            return Result.err(requested.failure().orElseThrow());
        }
        Optional<ManagedUser> target = repository.findUser(targetId);
        if (target.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "User not found");
        }
        String roleName = requested.successValue().orElseThrow().name();
        if (!repository.hasRole(targetId, roleName)) {
            return Result.ok(view(target.orElseThrow()));
        }
        if ("ADMIN".equals(roleName)) {
            List<UUID> admins = repository.lockActiveAdmins();
            if (admins.size() == 1 && admins.contains(targetId)) {
                return Result.err(ErrorCode.MARKETPLACE_LAST_ADMIN, "The last admin cannot be removed");
            }
        }
        Instant now = clock.now();
        repository.deleteRole(targetId, roleName);
        repository.insertAudit(actor.id(), String.join(",", actor.roles()), "ROLE_REVOKED", "USER", targetId,
                "{\"role\":\"" + roleName + "\"}", correlationId, now);
        roleCache.invalidate(targetId);
        return Result.ok(view(repository.findUser(targetId).orElseThrow()));
    }

    private Result<AdminRole> adminRole(String role) {
        Optional<AdminRole> parsed = AdminRole.from(role);
        if (parsed.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_INVALID_ROLE,
                    "Role cannot be granted or revoked through the admin API");
        }
        return Result.ok(parsed.get());
    }

    private AdminUserView view(ManagedUser user) {
        ArrayList<String> roles = new ArrayList<>();
        roles.add("USER");
        for (String role : user.roles()) {
            if (!roles.contains(role)) {
                roles.add(role);
            }
        }
        return new AdminUserView(user.id(), user.email(), user.displayName(), roles, user.status(),
                user.createdAt(), user.lastLoginAt());
    }
}
