package com.marketplace.platform.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.marketplace.support.RepositoryPaths;
import java.io.IOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("RULE-101: error catalogue stays in sync with the contract")
class ErrorCodeCatalogueTest {

    @Test
    @DisplayName("AC-002: every catalogue entry matches contracts/error-codes.md")
    void catalogue_matchesContract() throws IOException {
        Map<String, Integer> contract = parseContract();
        Map<String, Integer> catalogue = new LinkedHashMap<>();
        for (ErrorCode code : ErrorCode.values()) {
            catalogue.put(code.name(), code.status());
        }

        assertThat(catalogue).containsExactlyEntriesOf(contract);
    }

    @Test
    @DisplayName("AC-002: unknown codes are not resolvable")
    void unknownCode_isNotResolvable() {
        assertThat(ErrorCode.fromCode("MARKETPLACE_NOT_A_REAL_CODE")).isEmpty();
        assertThat(ErrorCode.fromCode("MARKETPLACE_NOT_FOUND")).contains(ErrorCode.MARKETPLACE_NOT_FOUND);
    }

    private static Map<String, Integer> parseContract() throws IOException {
        List<String> lines = Files.readAllLines(RepositoryPaths.resolve("specifications/contracts/error-codes.md"));
        Map<String, Integer> contract = new LinkedHashMap<>();
        for (String line : lines) {
            if (line.startsWith("| `MARKETPLACE")) {
                String[] parts = line.replace("|", " ").trim().split("\\s{2,}");
                contract.put(parts[0].replace("`", "").trim(), Integer.parseInt(parts[1].trim()));
            }
        }
        assertThat(contract).isNotEmpty();
        return contract;
    }
}
