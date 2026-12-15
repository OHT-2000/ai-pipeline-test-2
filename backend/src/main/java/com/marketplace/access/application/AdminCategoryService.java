package com.marketplace.access.application;

import com.marketplace.access.domain.AccessRepository;
import com.marketplace.access.domain.Category;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.ClockPort;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.FieldViolation;
import com.marketplace.platform.domain.Result;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Category administration use cases (FR-408).
 */
@Service
public class AdminCategoryService {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    private final AccessRepository repository;
    private final ClockPort clock;

    public AdminCategoryService(AccessRepository repository, ClockPort clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Lists every category, including inactive ones.
     *
     * @return categories in display order
     */
    public List<CategoryView> list() {
        return repository.findCategories().stream().map(this::view).toList();
    }

    /**
     * Creates a category (FR-408).
     *
     * @param actor authenticated admin
     * @param slug unique slug
     * @param name display name
     * @param sortOrder display order
     * @param correlationId request correlation id
     * @return created category or a business error
     */
    @Transactional
    public Result<CategoryView> create(CurrentUser actor, String slug, String name, int sortOrder,
            String correlationId) {
        List<FieldViolation> violations = new ArrayList<>();
        String normalizedSlug = slug == null ? "" : slug.trim().toLowerCase();
        String normalizedName = name == null ? "" : name.trim();
        if (!SLUG.matcher(normalizedSlug).matches() || normalizedSlug.length() > 60) {
            violations.add(new FieldViolation("slug", "use lower-case letters, numbers and single hyphens"));
        }
        validateName(normalizedName, violations);
        validateSort(sortOrder, violations);
        if (!violations.isEmpty()) {
            return Result.err(DomainError.validation("Invalid category", violations));
        }
        if (repository.categorySlugExists(normalizedSlug, null)) {
            return Result.err(ErrorCode.MARKETPLACE_CATEGORY_EXISTS, "Category slug already exists");
        }
        Instant now = clock.now();
        UUID id = repository.insertCategory(normalizedSlug, normalizedName, sortOrder, now);
        repository.insertAudit(actor.id(), String.join(",", actor.roles()), "CATEGORY_CREATED", "CATEGORY", id,
                "{\"slug\":\"" + normalizedSlug + "\"}", correlationId, now);
        return Result.ok(view(repository.findCategory(id).orElseThrow()));
    }

    /**
     * Updates a category name, order and active flag (FR-408).
     *
     * @param actor authenticated admin
     * @param id category id
     * @param name display name
     * @param sortOrder display order
     * @param active whether selectable
     * @param correlationId request correlation id
     * @return updated category or a business error
     */
    @Transactional
    public Result<CategoryView> update(CurrentUser actor, UUID id, String name, int sortOrder, boolean active,
            String correlationId) {
        Optional<Category> existing = repository.findCategory(id);
        if (existing.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Category not found");
        }
        List<FieldViolation> violations = new ArrayList<>();
        String normalizedName = name == null ? "" : name.trim();
        validateName(normalizedName, violations);
        validateSort(sortOrder, violations);
        if (!violations.isEmpty()) {
            return Result.err(DomainError.validation("Invalid category", violations));
        }
        Instant now = clock.now();
        repository.updateCategory(id, normalizedName, sortOrder, active, now);
        repository.insertAudit(actor.id(), String.join(",", actor.roles()), "CATEGORY_UPDATED", "CATEGORY", id,
                "{\"active\":" + active + "}", correlationId, now);
        return Result.ok(view(repository.findCategory(id).orElseThrow()));
    }

    /**
     * Deletes an unused category (FR-408).
     *
     * @param actor authenticated admin
     * @param id category id
     * @param correlationId request correlation id
     * @return success or a business error
     */
    @Transactional
    public Result<Boolean> delete(CurrentUser actor, UUID id, String correlationId) {
        Optional<Category> existing = repository.findCategory(id);
        if (existing.isEmpty()) {
            return Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Category not found");
        }
        if (repository.categoryHasListings(id)) {
            return Result.err(ErrorCode.MARKETPLACE_CATEGORY_IN_USE,
                    "Category has listings and cannot be deleted");
        }
        Instant now = clock.now();
        repository.deleteCategory(id);
        repository.insertAudit(actor.id(), String.join(",", actor.roles()), "CATEGORY_DELETED", "CATEGORY", id,
                "{\"slug\":\"" + existing.orElseThrow().slug() + "\"}", correlationId, now);
        return Result.ok(Boolean.TRUE);
    }

    private void validateName(String name, List<FieldViolation> violations) {
        if (name.isEmpty() || name.length() > 80) {
            violations.add(new FieldViolation("name", "must be between 1 and 80 characters"));
        }
    }

    private void validateSort(int sortOrder, List<FieldViolation> violations) {
        if (sortOrder < 0 || sortOrder > 10000) {
            violations.add(new FieldViolation("sortOrder", "must be between 0 and 10000"));
        }
    }

    private CategoryView view(Category category) {
        return new CategoryView(category.id(), category.slug(), category.name(), category.sortOrder(),
                category.active());
    }
}
