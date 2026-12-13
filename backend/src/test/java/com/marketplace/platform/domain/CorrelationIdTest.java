package com.marketplace.platform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("FR-104: correlation id handling")
class CorrelationIdTest {

    @Test
    @DisplayName("AC-199: a valid UUID header is preserved unchanged")
    void validUuid_isPreserved() {
        String supplied = UUID.randomUUID().toString();

        assertThat(CorrelationId.fromHeader(supplied).value()).isEqualTo(supplied);
    }

    @Test
    @DisplayName("AC-199: a missing header generates a UUID")
    void missingHeader_generatesUuid() {
        CorrelationId generated = CorrelationId.fromHeader(null);

        assertThat(UUID.fromString(generated.value()).toString()).isEqualTo(generated.value());
    }

    @Test
    @DisplayName("AC-199: an invalid header generates a different UUID")
    void invalidHeader_generatesUuid() {
        CorrelationId generated = CorrelationId.fromHeader("not-a-uuid");

        assertThat(generated.value()).isNotEqualTo("not-a-uuid");
        assertThat(UUID.fromString(generated.value()).toString()).isEqualTo(generated.value());
    }

    @Test
    @DisplayName("AC-199: non-canonical UUID strings are treated as invalid")
    void nonCanonicalUuid_isRejected() {
        assertThat(CorrelationId.isValidUuid("1-1-1-1-1")).isFalse();
        assertThat(CorrelationId.isValidUuid("")).isFalse();
        assertThat(CorrelationId.isValidUuid(UUID.randomUUID().toString().toUpperCase())).isTrue();
    }
}
