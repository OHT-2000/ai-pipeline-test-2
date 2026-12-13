package com.marketplace.platform.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.platform.domain.IdempotencyStore;
import com.marketplace.platform.domain.IdempotencyStore.StoredResponse;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.ObjectMapper;

@Tag("feature-001")
@DisplayName("RULE-105: idempotency filter path scope")
class IdempotencyFilterScopeTest {

    private final IdempotencyStore store = new NoopStore();
    private final ProblemDetailsFactory problems = new ProblemDetailsFactory();

    @Test
    @DisplayName("RULE-105: enabled with no configured paths requires no key")
    void enabledWithoutPaths_filtersNothing() {
        IdempotencyFilter filter = new IdempotencyFilter(store, problems, new ObjectMapper(), "");

        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/test/counter"))).isTrue();
    }

    @Test
    @DisplayName("RULE-105: only configured mutating paths are filtered")
    void configuredPath_isFiltered() {
        IdempotencyFilter filter = new IdempotencyFilter(store, problems, new ObjectMapper(),
                "/api/v1/test/counter");

        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/test/counter"))).isFalse();
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/test/validate"))).isTrue();
        assertThat(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/v1/test/counter"))).isTrue();
    }

    private static final class NoopStore implements IdempotencyStore {

        @Override
        public Optional<StoredResponse> find(UUID userId, String key) {
            return Optional.empty();
        }

        @Override
        public boolean reserve(UUID userId, String key, String endpoint, String requestHash) {
            return false;
        }

        @Override
        public void complete(UUID userId, String key, StoredResponse response) {
        }

        @Override
        public void release(UUID userId, String key) {
        }
    }
}
