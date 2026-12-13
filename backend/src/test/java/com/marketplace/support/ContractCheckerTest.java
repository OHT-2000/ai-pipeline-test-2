package com.marketplace.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.ContractChecker.Route;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("AC-007: contract comparison detects drift")
class ContractCheckerTest {

    @Test
    @DisplayName("AC-007: an implemented route absent from the contract is reported")
    void missingContractEntry_isReported() {
        Set<Route> implemented = Set.of(new Route("GET", "/api/v1/health"), new Route("GET", "/api/v1/secret"));
        Map<Route, Integer> contract = Map.of(new Route("GET", "/api/v1/health"), 200);

        assertThat(ContractChecker.violations(implemented, contract, Map.of()))
                .containsExactly("Implemented route missing from contracts/api-v1.md: GET /api/v1/secret");
    }

    @Test
    @DisplayName("AC-007: a differing success status is reported")
    void differingStatus_isReported() {
        Route health = new Route("GET", "/api/v1/health");
        Set<Route> implemented = Set.of(health);
        Map<Route, Integer> contract = Map.of(health, 200);

        assertThat(ContractChecker.violations(implemented, contract, Map.of(health, 201)))
                .singleElement()
                .asString()
                .contains("Contract success status differs");
    }
}
