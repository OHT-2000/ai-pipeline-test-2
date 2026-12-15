package com.marketplace.selling.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.selling.application.ListingDraftCommand;
import com.marketplace.selling.application.ListingService;
import com.marketplace.selling.application.SellingPage;
import com.marketplace.selling.application.SellingViews;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Seller listing endpoints from contracts/api-v1.md §6.
 */
@RestController
@RequestMapping("/api/v1/listings")
public class ListingController {

    private final ListingService listings;
    private final ProblemDetailsFactory problems;

    public ListingController(ListingService listings, ProblemDetailsFactory problems) {
        this.listings = listings;
        this.problems = problems;
    }

    @PostMapping
    public ResponseEntity<?> create(@AuthenticationPrincipal CurrentUser actor,
            @RequestBody SellingRequests.ListingDraftRequest body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<SellingViews.ListingManageView> result = listings.create(actor, command(body));
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }

    @GetMapping("/mine")
    public ResponseEntity<?> mine(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<SellingPage<SellingViews.ListingManageView>> result = listings.list(actor, status, page, size);
        return ResultHttpMapper.toResponse(result, request, problems);
    }

    @GetMapping("/{id}/manage")
    public ResponseEntity<?> manage(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listings.manage(actor, id), request, problems);
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody SellingRequests.ListingDraftRequest body, @RequestParam int version,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listings.update(actor, id, version, command(body)), request,
                problems);
    }

    @PostMapping("/{id}/publish")
    public ResponseEntity<?> publish(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody SellingRequests.VersionRequest body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listings.publish(actor, id, body.version()), request, problems);
    }

    @PostMapping("/{id}/archive")
    public ResponseEntity<?> archive(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody SellingRequests.VersionRequest body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listings.archive(actor, id, body.version()), request, problems);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<Boolean> result = listings.delete(actor, id);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/images")
    public ResponseEntity<?> attach(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody SellingRequests.AttachImageRequest body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        if (body.mediaId() == null) {
            return ResultHttpMapper.toResponse(Result.err(ErrorCode.MARKETPLACE_MEDIA_NOT_FOUND,
                    "mediaId is required"), request, problems);
        }
        return ResultHttpMapper.toResponse(listings.attachImage(actor, id, body.mediaId(),
                Boolean.TRUE.equals(body.primary())), request, problems);
    }

    @PatchMapping("/{id}/images/{imageId}")
    public ResponseEntity<?> reorder(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @PathVariable UUID imageId, @RequestBody SellingRequests.ReorderImageRequest body,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listings.reorderImage(actor, id, imageId, body.position()), request,
                problems);
    }

    @DeleteMapping("/{id}/images/{imageId}")
    public ResponseEntity<?> remove(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @PathVariable UUID imageId, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listings.removeImage(actor, id, imageId), request, problems);
    }

    private static ListingDraftCommand command(SellingRequests.ListingDraftRequest body) {
        if (body == null) {
            return null;
        }
        ListingDraftCommand.AuctionInput auction = body.auction() == null ? null
                : new ListingDraftCommand.AuctionInput(body.auction().startPrice(),
                        body.auction().reservePrice(), body.auction().buyNowPrice(),
                        body.auction().minimumIncrement(), body.auction().endsAt());
        return new ListingDraftCommand(body.title(), body.description(), body.categoryId(), body.condition(),
                body.saleMode(), body.price(), auction);
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }
}
