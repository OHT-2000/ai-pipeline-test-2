package com.marketplace.platform.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

@Tag("feature-001")
@DisplayName("FR-106: required secrets outside the local profile")
class RequiredSecretsTest {

    private final RequiredSecretsEnvironmentPostProcessor processor = new RequiredSecretsEnvironmentPostProcessor();

    @Test
    @DisplayName("AC-200: the local profile uses documented synthetic defaults")
    void localProfile_allowsStartupWithoutSecrets() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("local");

        assertThatCode(() -> processor.postProcessEnvironment(environment, null)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("AC-200: a non-local profile without secrets fails fast")
    void nonLocalProfileWithoutSecrets_failsFast() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("ci");

        assertThatThrownBy(() -> processor.postProcessEnvironment(environment, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET")
                .hasMessageContaining("DB_PASSWORD");
    }

    @Test
    @DisplayName("AC-200: a non-local profile with secrets starts")
    void nonLocalProfileWithSecrets_starts() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("ci");
        environment.setProperty("JWT_SECRET", "synthetic-test-secret");
        environment.setProperty("DB_PASSWORD", "synthetic-test-password");

        assertThatCode(() -> processor.postProcessEnvironment(environment, null)).doesNotThrowAnyException();
    }
}
