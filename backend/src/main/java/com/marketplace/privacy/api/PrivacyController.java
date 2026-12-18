package com.marketplace.privacy.api;

import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.CorrelationIdFilter;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import com.marketplace.privacy.application.CancelErasure;
import com.marketplace.privacy.application.DownloadExport;
import com.marketplace.privacy.application.ListOwnPrivacyRequests;
import com.marketplace.privacy.application.RequestErasure;
import com.marketplace.privacy.application.RequestExport;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Owner privacy endpoints from contracts/api-v1.md §14 (FR-1303, FR-1304).
 */
@RestController
@RequestMapping("/api/v1/me/privacy")
public class PrivacyController {

    private static final MediaType ZIP = MediaType.parseMediaType("application/zip");

    private final RequestExport requestExport;
    private final RequestErasure requestErasure;
    private final CancelErasure cancelErasure;
    private final ListOwnPrivacyRequests listRequests;
    private final DownloadExport downloadExport;
    private final ProblemDetailsFactory problems;

    public PrivacyController(RequestExport requestExport, RequestErasure requestErasure,
            CancelErasure cancelErasure, ListOwnPrivacyRequests listRequests, DownloadExport downloadExport,
            ProblemDetailsFactory problems) {
        this.requestExport = requestExport;
        this.requestErasure = requestErasure;
        this.cancelErasure = cancelErasure;
        this.listRequests = listRequests;
        this.downloadExport = downloadExport;
        this.problems = problems;
    }

    /**
     * Requests an export archive (AC-140, AC-229).
     *
     * @param actor authenticated owner
     * @param body optional subject id
     * @param request current request
     * @return 202 with the request id
     */
    @PostMapping("/exports")
    public ResponseEntity<?> requestExport(@AuthenticationPrincipal CurrentUser actor,
            @RequestBody(required = false) PrivacyRequests.ActorScoped body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<PrivacyViews.ExportRequest> result = requestExport.execute(actor,
                body == null ? null : body.userId());
        if (!result.isOk()) {
            return ResultHttpMapper.toResponse(result, request, problems);
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result.successValue().orElseThrow());
    }

    /**
     * Starts erasure for the authenticated account (AC-142, AC-229).
     *
     * @param actor authenticated owner
     * @param body optional subject id
     * @param request current request
     * @return 202 with the request id and grace expiry
     */
    @PostMapping("/erasure")
    public ResponseEntity<?> requestErasure(@AuthenticationPrincipal CurrentUser actor,
            @RequestBody(required = false) PrivacyRequests.ActorScoped body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<PrivacyViews.ErasureRequest> result = requestErasure.execute(actor,
                body == null ? null : body.userId());
        if (!result.isOk()) {
            return ResultHttpMapper.toResponse(result, request, problems);
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(result.successValue().orElseThrow());
    }

    /**
     * Cancels the owner's erasure request during grace (AC-143, AC-193).
     *
     * @param actor authenticated owner
     * @param request current request
     * @return the restored account status
     */
    @PostMapping("/erasure/cancel")
    public ResponseEntity<?> cancelErasure(@AuthenticationPrincipal CurrentUser actor,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<String> result = cancelErasure.execute(actor.id());
        if (!result.isOk()) {
            return ResultHttpMapper.toResponse(result, request, problems);
        }
        return ResponseEntity.ok(Map.of("status", result.successValue().orElseThrow()));
    }

    /**
     * Lists the owner's privacy requests.
     *
     * @param actor authenticated owner
     * @param request current request
     * @return request metadata, never archive contents
     */
    @GetMapping("/requests")
    public ResponseEntity<?> requests(@AuthenticationPrincipal CurrentUser actor, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listRequests.execute(actor), request, problems);
    }

    /**
     * Downloads an owner-only export archive (AC-141, AC-149).
     *
     * @param actor authenticated owner
     * @param requestId export request id
     * @param request current request
     * @return the ZIP, 404 for a foreign or unknown id, or 410 for an expired link
     */
    @GetMapping("/exports/{requestId}/download")
    public ResponseEntity<?> download(@AuthenticationPrincipal CurrentUser actor,
            @PathVariable UUID requestId, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<DownloadExport.ExportDownload> result = downloadExport.execute(actor, requestId);
        if (!result.isOk()) {
            DomainError error = result.failure().orElseThrow();
            if ("EXPORT_LINK_EXPIRED".equals(error.meta().get("reason"))) {
                return gone(error, request);
            }
            return problems.response(error, request);
        }
        DownloadExport.ExportDownload download = result.successValue().orElseThrow();
        return ResponseEntity.ok()
                .contentType(ZIP)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(download.filename()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new ByteArrayResource(download.content()));
    }

    private ResponseEntity<ProblemDetail> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }

    private ResponseEntity<ProblemDetail> gone(DomainError error, HttpServletRequest request) {
        ProblemDetail problem = problems.document(error, CorrelationIdFilter.current(request));
        problem.setStatus(HttpStatus.GONE.value());
        return ResponseEntity.status(HttpStatus.GONE).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
