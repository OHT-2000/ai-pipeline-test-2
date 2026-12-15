package com.marketplace.access.application;

import java.util.UUID;

/**
 * Category projection from contracts/api-v1.md §4.
 *
 * @param id category id
 * @param slug slug
 * @param name display name
 * @param sortOrder display order
 * @param active whether selectable
 */
public record CategoryView(UUID id, String slug, String name, int sortOrder, boolean active) {
}
