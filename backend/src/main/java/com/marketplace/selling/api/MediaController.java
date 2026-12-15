package com.marketplace.selling.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.selling.application.MediaService;
import com.marketplace.selling.application.SellingViews;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Media upload and content endpoints from contracts/api-v1.md §5.
 */
@RestController
@RequestMapping("/api/v1/media")
public class MediaController {

    private final MediaService media;
    private final ProblemDetailsFactory problems;

    public MediaController(MediaService media, ProblemDetailsFactory problems) {
        this.media = media;
        this.problems = problems;
    }

    @PostMapping("/uploads")
    public ResponseEntity<?> upload(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam("file") MultipartFile file, @RequestParam("purpose") String purpose,
            HttpServletRequest request) {
        if (actor == null) {
            return problems.response(com.marketplace.platform.domain.DomainError.of(
                    com.marketplace.platform.domain.ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<SellingViews.MediaUploadView> result = media.upload(actor, file, purpose);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }

    @GetMapping("/{mediaId}/content")
    public ResponseEntity<?> content(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID mediaId,
            HttpServletRequest request) {
        Result<SellingViews.MediaContent> result = media.content(actor, mediaId);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        SellingViews.MediaContent content = result.successValue().orElseThrow();
        CacheControl cache = content.publicCache()
                ? CacheControl.maxAge(java.time.Duration.ofDays(365)).cachePublic().immutable()
                : CacheControl.noStore();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(content.contentType()))
                .cacheControl(cache).body(content.bytes());
    }

    @DeleteMapping("/{mediaId}")
    public ResponseEntity<?> delete(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID mediaId,
            HttpServletRequest request) {
        if (actor == null) {
            return problems.response(com.marketplace.platform.domain.DomainError.of(
                    com.marketplace.platform.domain.ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                    "Access token is missing or invalid"), request);
        }
        Result<Boolean> result = media.delete(actor, mediaId);
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.noContent().build();
    }
}
