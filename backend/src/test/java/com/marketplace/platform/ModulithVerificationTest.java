package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.marketplace.MarketplaceApplication;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

@Tag("feature-001")
@DisplayName("FR-109 / AC-161: Spring Modulith module boundaries")
class ModulithVerificationTest {

    @Test
    @DisplayName("AC-161: the empty module baseline verifies")
    void emptyModuleBaseline_verifies() {
        ApplicationModules modules = ApplicationModules.of(MarketplaceApplication.class);

        assertThatCode(modules::verify).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("AC-161: a dependency on a non-exposed internal type fails verification")
    void illegalCrossModuleAccess_failsVerification() {
        ApplicationModules modules = ApplicationModules.of("fixture.illegal", new ImportOption.OnlyIncludeTests());

        assertThatThrownBy(modules::verify)
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("non-exposed");
    }

    @Test
    @DisplayName("AC-161: an introduced module cycle fails verification")
    void moduleCycle_failsVerification() {
        ApplicationModules modules = ApplicationModules.of("fixture.cycle", new ImportOption.OnlyIncludeTests());

        assertThatThrownBy(modules::verify)
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("cycle");
    }
}
