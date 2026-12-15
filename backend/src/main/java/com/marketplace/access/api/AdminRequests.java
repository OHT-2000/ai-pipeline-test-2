package com.marketplace.access.api;

/**
 * Request bodies for admin role and category endpoints.
 */
public final class AdminRequests {

    private AdminRequests() {
    }

    /**
     * Role grant body.
     *
     * @param role MODERATOR or ADMIN
     */
    public record RoleChange(String role) {
    }

    /**
     * Category create body.
     *
     * @param slug unique slug
     * @param name display name
     * @param sortOrder display order
     */
    public record CategoryCreate(String slug, String name, int sortOrder) {
    }

    /**
     * Category update body.
     *
     * @param name display name
     * @param sortOrder display order
     * @param active whether selectable
     */
    public record CategoryUpdate(String name, int sortOrder, boolean active) {
    }
}
