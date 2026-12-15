package com.marketplace.access.domain;

import java.util.UUID;

/**
 * Flat marketplace category (DB-007, FR-408).
 *
 * @param id category id
 * @param slug stable URL slug
 * @param name display name
 * @param sortOrder display order
 * @param active whether the category is selectable
 */
public record Category(UUID id, String slug, String name, int sortOrder, boolean active) {
}
