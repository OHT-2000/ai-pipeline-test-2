package com.marketplace.catalog.api;

import com.marketplace.catalog.application.CatalogService;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Anonymous catalog endpoints from contracts/api-v1.md §7.
 */
@RestController
@RequestMapping("/api/v1/catalog/listings")
public class CatalogController {

    private final CatalogService catalog;
    private final ProblemDetailsFactory problems;

    public CatalogController(CatalogService catalog, ProblemDetailsFactory problems) {
        this.catalog = catalog;
        this.problems = problems;
    }

    @GetMapping
    public ResponseEntity<?> search(@RequestParam(required = false) String query,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String saleMode,
            @RequestParam(required = false) String minPriceMinor,
            @RequestParam(required = false) String maxPriceMinor,
            @RequestParam(required = false) String postedFrom,
            @RequestParam(required = false) String postedTo,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size,
            HttpServletRequest request) {
        var result = catalog.search(query, category, saleMode, minPriceMinor, maxPriceMinor, postedFrom,
                postedTo, sort, page, size);
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> detail(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        var result = catalog.detail(actor, id);
        return ResultHttpMapper.toResponse(result, request, problems);
    }
}
