package com.marketplace.privacy.application;

import com.marketplace.privacy.domain.PrivacyRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Assembles the subject's personal data document for an export (FR-1303, RULE-1302).
 *
 * <p>Only the subject's rows are included; counterparties appear as pseudonymous ids and never as
 * profile data. Password hashes and token material are never selected.
 */
@Service
public class ExportAssembler {

    private final PrivacyRepository repository;
    private final ObjectMapper objectMapper;

    public ExportAssembler(PrivacyRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    /**
     * Builds the {@code data.json} payload.
     *
     * @param userId subject account id
     * @param generatedAt generation instant
     * @return UTF-8 JSON bytes
     */
    public byte[] assemble(UUID userId, Instant generatedAt) {
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("generatedAt", generatedAt);
        document.put("profile", repository.exportProfile(userId));
        document.put("consents", repository.exportConsents(userId));
        document.put("listings", repository.exportListings(userId));
        document.put("bids", repository.exportBids(userId));
        document.put("orders", repository.exportOrders(userId));
        document.put("payments", repository.exportPayments(userId));
        document.put("ratings", repository.exportRatings(userId));
        document.put("comments", repository.exportComments(userId));
        document.put("inquiryThreads", repository.exportInquiryThreads(userId));
        document.put("inquiryMessages", repository.exportInquiryMessages(userId));
        document.put("reports", repository.exportReports(userId));
        document.put("auditEntries", repository.exportAuditEntries(userId));
        return objectMapper.writeValueAsBytes(document);
    }
}
