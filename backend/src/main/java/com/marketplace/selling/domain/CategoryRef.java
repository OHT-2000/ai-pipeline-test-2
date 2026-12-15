package com.marketplace.selling.domain;

import java.util.UUID;

/**
 * Public category reference data (DB-007).
 *
 * @param id category id
 * @param slug stable slug
 * @param name display name
 * @param active whether the category can be selected
 */
public record CategoryRef(UUID id, String slug, String name, boolean active) {
}
