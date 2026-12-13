package com.marketplace.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compares implemented routes with the versioned API contract (AC-007).
 */
public final class ContractChecker {

    private ContractChecker() {
    }

    /**
     * Route identity.
     *
     * @param method HTTP method
     * @param path full path including the version prefix
     */
    public record Route(String method, String path) {
    }

    /**
     * Finds contract drift.
     *
     * @param implemented routes exposed by the application
     * @param contract routes declared in contracts/api-v1.md with their success status
     * @param declaredStatuses success status the implementation declares for a route
     * @return human readable violations, empty when the implementation matches the contract
     */
    public static List<String> violations(Set<Route> implemented, Map<Route, Integer> contract,
            Map<Route, Integer> declaredStatuses) {
        List<String> violations = new ArrayList<>();
        for (Route route : implemented) {
            if (!contract.containsKey(route)) {
                violations.add("Implemented route missing from contracts/api-v1.md: " + route.method() + " "
                        + route.path());
                continue;
            }
            Integer declared = declaredStatuses.get(route);
            if (declared != null && !declared.equals(contract.get(route))) {
                violations.add("Contract success status differs for " + route.method() + " " + route.path()
                        + ": contract=" + contract.get(route) + " implementation=" + declared);
            }
        }
        return violations;
    }
}
