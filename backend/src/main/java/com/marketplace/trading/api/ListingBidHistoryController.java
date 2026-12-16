package com.marketplace.trading.api;

import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.trading.application.AuctionQueryService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public bid history of a listing from contracts/api-v1.md §7 (bid rows owned by FEAT-007).
 */
@RestController
@RequestMapping("/api/v1/catalog/listings")
public class ListingBidHistoryController {

    private final AuctionQueryService queries;
    private final ProblemDetailsFactory problems;

    public ListingBidHistoryController(AuctionQueryService queries, ProblemDetailsFactory problems) {
        this.queries = queries;
        this.problems = problems;
    }

    /**
     * Lists accepted bids with masked bidder names.
     *
     * @param id listing id
     * @param page zero-based page
     * @param size page size
     * @param request current request
     * @return page of bids or a problem document
     */
    @GetMapping("/{id}/bids")
    public ResponseEntity<?> bids(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return ResultHttpMapper.toResponse(queries.bids(id, page, size), request, problems);
    }
}
