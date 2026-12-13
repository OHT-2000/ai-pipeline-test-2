package com.marketplace.platform.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("Result pattern")
class ResultTest {

    @Test
    @DisplayName("RULE-104: Ok carries a value and no error")
    void ok_carriesValueAndNoError() {
        Result<String> result = Result.ok("listing-1");

        assertThat(result.isOk()).isTrue();
        assertThat(result.successValue()).contains("listing-1");
        assertThat(result.failure()).isEmpty();
    }

    @Test
    @DisplayName("RULE-104: Err carries a domain error and no value")
    void err_carriesErrorAndNoValue() {
        Result<String> result = Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found");

        assertThat(result.isOk()).isFalse();
        assertThat(result.successValue()).isEmpty();
        assertThat(result.failure()).contains(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "Listing not found"));
    }

    @Test
    @DisplayName("RULE-104: map transforms Ok and leaves Err untouched")
    void map_transformsOkAndLeavesErrUntouched() {
        assertThat(Result.ok(2).map(value -> value * 2).successValue()).contains(4);

        Result<Integer> failure = Result.err(ErrorCode.MARKETPLACE_NOT_FOUND, "missing");
        Result<String> mapped = failure.map(Object::toString);
        assertThat(mapped.isOk()).isFalse();
        assertThat(mapped.failure()).contains(DomainError.of(ErrorCode.MARKETPLACE_NOT_FOUND, "missing"));
    }

    @Test
    @DisplayName("RULE-104: flatMap composes results and short-circuits Err")
    void flatMap_composesAndShortCircuits() {
        assertThat(Result.ok(3).flatMap(value -> Result.ok(value + 1)).successValue()).contains(4);

        Result<Integer> failure = Result.err(ErrorCode.MARKETPLACE_VALIDATION_FAILED, "invalid");
        assertThat(failure.flatMap(value -> Result.ok(value + 1)).isOk()).isFalse();
    }

    @Test
    @DisplayName("RULE-104: results reject null payloads")
    void nullPayloads_areRejected() {
        assertThatNullPointerException().isThrownBy(() -> Result.ok(null));
        assertThatNullPointerException().isThrownBy(() -> Result.err((DomainError) null));
    }

    @Test
    @DisplayName("RULE-104: DomainError exposes the catalogue status and copies violations")
    void domainError_exposesStatusAndViolations() {
        DomainError error = new DomainError(ErrorCode.MARKETPLACE_VALIDATION_FAILED, "invalid",
                java.util.List.of(new FieldViolation("title", "must not be blank")));

        assertThat(error.status()).isEqualTo(400);
        assertThat(error.violations()).hasSize(1);
        assertThat(error.violations().get(0).field()).isEqualTo("title");
    }
}
