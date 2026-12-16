package com.marketplace.communication.api;

import com.marketplace.communication.application.CloseInquiry;
import com.marketplace.communication.application.GetInquiry;
import com.marketplace.communication.application.ListInquiries;
import com.marketplace.communication.application.OpenInquiry;
import com.marketplace.communication.application.SendMessage;
import com.marketplace.identity.application.CurrentUser;
import com.marketplace.platform.api.ResultHttpMapper;
import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import com.marketplace.platform.domain.Result;
import com.marketplace.platform.infrastructure.web.ProblemDetailsFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inquiry endpoints from contracts/api-v1.md §10. Participant access is enforced by relationship, never
 * by knowledge of an id; there is no admin or moderator message-read route (RULE-905).
 */
@RestController
@RequestMapping("/api/v1/inquiries")
public class InquiryController {

    private final OpenInquiry openInquiry;
    private final ListInquiries listInquiries;
    private final GetInquiry getInquiry;
    private final SendMessage sendMessage;
    private final CloseInquiry closeInquiry;
    private final ProblemDetailsFactory problems;

    public InquiryController(OpenInquiry openInquiry, ListInquiries listInquiries, GetInquiry getInquiry,
            SendMessage sendMessage, CloseInquiry closeInquiry, ProblemDetailsFactory problems) {
        this.openInquiry = openInquiry;
        this.listInquiries = listInquiries;
        this.getInquiry = getInquiry;
        this.sendMessage = sendMessage;
        this.closeInquiry = closeInquiry;
        this.problems = problems;
    }

    @PostMapping
    public ResponseEntity<?> open(@AuthenticationPrincipal CurrentUser actor,
            @RequestBody(required = false) OpenInquiryRequest body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        UUID listingId = body == null ? null : body.listingId();
        return ResultHttpMapper.toResponse(openInquiry.execute(actor, listingId), request, problems);
    }

    @GetMapping
    public ResponseEntity<?> list(@AuthenticationPrincipal CurrentUser actor,
            @RequestParam(required = false) String role,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(listInquiries.execute(actor, role, page, size), request, problems);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> detail(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(getInquiry.execute(actor, id), request, problems);
    }

    @PostMapping("/{id}/messages")
    public ResponseEntity<?> send(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            @RequestBody(required = false) SendMessageRequest body, HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        Result<?> result = sendMessage.execute(actor, id, body == null ? null : body.body());
        if (!result.isOk()) {
            return problems.response(result.failure().orElseThrow(), request);
        }
        return ResponseEntity.status(201).body(result.successValue().orElseThrow());
    }

    @PostMapping("/{id}/close")
    public ResponseEntity<?> close(@AuthenticationPrincipal CurrentUser actor, @PathVariable UUID id,
            HttpServletRequest request) {
        if (actor == null) {
            return unauthenticated(request);
        }
        return ResultHttpMapper.toResponse(closeInquiry.execute(actor, id), request, problems);
    }

    private ResponseEntity<?> unauthenticated(HttpServletRequest request) {
        return problems.response(DomainError.of(ErrorCode.MARKETPLACE_UNAUTHENTICATED,
                "Access token is missing or invalid"), request);
    }

    /** Request body for opening an inquiry. */
    public record OpenInquiryRequest(UUID listingId) {
    }

    /** Request body for sending a message. */
    public record SendMessageRequest(String body) {
    }
}
