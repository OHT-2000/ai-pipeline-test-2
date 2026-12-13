package com.marketplace.platform.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.platform.domain.DomainError;
import com.marketplace.platform.domain.ErrorCode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;

@Tag("feature-001")
@DisplayName("RULE-101: problem document shape")
class ProblemDetailsFactoryTest {

    private final ProblemDetailsFactory factory = new ProblemDetailsFactory();

    @Test
    @DisplayName("CR-006: a non-empty meta object is serialized in the problem document")
    void meta_isSerializedWhenPresent() {
        DomainError error = DomainError.of(ErrorCode.MARKETPLACE_BID_TOO_LOW, "Bid is too low",
                Map.of("minimumAcceptableAmountMinor", 1050));

        ProblemDetail document = factory.document(error, "correlation-id");

        assertThat(document.getProperties()).containsEntry("meta", Map.of("minimumAcceptableAmountMinor", 1050));
        assertThat(document.getProperties()).containsEntry("code", "MARKETPLACE_BID_TOO_LOW");
    }

    @Test
    @DisplayName("CR-006: the default document keeps errors[] empty and omits meta")
    void defaultDocument_hasNoMetaAndEmptyErrors() {
        DomainError error = DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Not found");

        ProblemDetail document = factory.document(error, "correlation-id");

        assertThat(document.getProperties()).containsEntry("errors", List.of());
        assertThat(document.getProperties()).doesNotContainKey("meta");
    }
}
