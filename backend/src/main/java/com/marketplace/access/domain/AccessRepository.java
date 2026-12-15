package com.marketplace.access.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence port for access-control administration.
 */
public interface AccessRepository {

    Optional<ManagedUser> findUser(UUID userId);

    List<ManagedUser> findUsers(UserQuery query);

    long countUsers(UserQuery query);

    boolean hasRole(UUID userId, String role);

    void insertRole(UUID userId, String role, UUID grantedBy, Instant now);

    boolean deleteRole(UUID userId, String role);

    List<UUID> lockActiveAdmins();

    void insertAudit(UUID actorId, String actorRoles, String action, String targetType, UUID targetId,
            String metadata, String correlationId, Instant at);

    List<Category> findCategories();

    Optional<Category> findCategory(UUID id);

    UUID insertCategory(String slug, String name, int sortOrder, Instant now);

    void updateCategory(UUID id, String name, int sortOrder, boolean active, Instant now);

    void deleteCategory(UUID id);

    boolean categoryHasListings(UUID id);

    boolean categorySlugExists(String slug, UUID excludingId);
}
