package com.marketplace.selling.api;

import com.marketplace.selling.application.SellingViews;
import com.marketplace.selling.domain.ListingRepository;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public active category reference data (FR-512).
 */
@RestController
@RequestMapping("/api/v1/categories")
public class CategoryController {

    private final ListingRepository repository;

    public CategoryController(ListingRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<SellingViews.CategoryView> list() {
        return repository.findActiveCategories().stream()
                .map(category -> new SellingViews.CategoryView(category.id(), category.slug(), category.name()))
                .toList();
    }
}
