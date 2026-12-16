package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.AbstractIntegrationTest;
import com.marketplace.support.ContractChecker;
import com.marketplace.support.ContractChecker.Route;
import com.marketplace.support.RepositoryPaths;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@Tag("feature-001")
@DisplayName("AC-007: implemented routes match contracts/api-v1.md")
class ApiContractTest extends AbstractIntegrationTest {

    private static final Pattern CONTRACT_ROW =
            Pattern.compile("^\\|\\s*(GET|POST|PUT|PATCH|DELETE)\\s*\\|\\s*`([^`]+)`\\s*\\|.*$");
    private static final Pattern SUCCESS_STATUS = Pattern.compile("\\b(2\\d\\d)\\b");
    private static final String BASE_PATH = "/api/v1";

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    @DisplayName("AC-007: the health contract row declares auth, success and error statuses")
    void healthContractRow_declaresAuthSuccessAndErrors() throws Exception {
        String row = Files.readAllLines(RepositoryPaths.resolve("specifications/contracts/api-v1.md")).stream()
                .filter(line -> line.matches("^\\|\\s*GET\\s*\\|\\s*`/health`.*$"))
                .findFirst()
                .orElseThrow();
        String[] cells = row.split("\\|");

        assertThat(cells[3]).contains("anonymous");
        assertThat(cells[4]).contains("200", "503");
        assertThat(cells[5]).contains("503");
    }

    @Test
    @DisplayName("AC-007: every implemented route exists in the contract with the declared success status")
    void implementedRoutes_matchContract() throws Exception {
        Set<Route> implemented = implementedRoutes();
        Map<Route, Integer> contract = parseContract();
        Map<Route, Integer> declaredStatuses = Map.of(new Route("GET", BASE_PATH + "/health"), 200);

        assertThat(implemented).contains(new Route("GET", BASE_PATH + "/health"));
        assertThat(ContractChecker.violations(implemented, contract, declaredStatuses)).isEmpty();
    }

    private Set<Route> implementedRoutes() {
        return handlerMapping.getHandlerMethods().keySet().stream()
                .flatMap(info -> routesOf(info).stream())
                .filter(route -> route.path().startsWith(BASE_PATH))
                .collect(Collectors.toSet());
    }

    private static Set<Route> routesOf(RequestMappingInfo info) {
        Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
        return info.getPatternValues().stream()
                .flatMap(path -> methods.isEmpty()
                        ? java.util.stream.Stream.of(new Route("ANY", path))
                        : methods.stream().map(method -> new Route(method.name(), path)))
                .collect(Collectors.toSet());
    }

    private static Map<Route, Integer> parseContract() throws Exception {
        Map<Route, Integer> contract = new LinkedHashMap<>();
        for (String line : Files.readAllLines(RepositoryPaths.resolve("specifications/contracts/api-v1.md"))) {
            Matcher row = CONTRACT_ROW.matcher(line);
            if (!row.matches()) {
                continue;
            }
            String method = row.group(1);
            String path = row.group(2);
            if (!path.startsWith("/")) {
                continue;
            }
            String[] cells = line.split("\\|");
            // Rows such as the SSE stream declare their success as prose; they still belong to the
            // contract, so the route is recorded with an unknown success status (null).
            contract.put(new Route(method, BASE_PATH + path), firstSuccessStatus(cells));
        }
        assertThat(contract).containsKey(new Route("GET", BASE_PATH + "/health"));
        return new HashMap<>(contract);
    }

    private static Integer firstSuccessStatus(String[] cells) {
        for (String cell : cells) {
            Matcher status = SUCCESS_STATUS.matcher(cell);
            if (status.find()) {
                return Integer.valueOf(status.group(1));
            }
        }
        return null;
    }
}
