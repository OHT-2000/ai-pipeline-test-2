package com.marketplace.platform.infrastructure.config;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.util.StringUtils;

/**
 * Fails fast when a required secret is absent outside the {@code local} profile (FR-106, AC-200).
 *
 * <p>Local development may use the documented synthetic defaults. Any other profile must supply
 * the secrets as environment variables.
 */
public class RequiredSecretsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final List<String> REQUIRED_SECRETS = List.of("JWT_SECRET", "DB_PASSWORD");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (isLocal(environment)) {
            return;
        }
        List<String> missing = REQUIRED_SECRETS.stream()
                .filter(secret -> !StringUtils.hasText(environment.getProperty(secret)))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Missing required configuration outside the local profile: " + missing
                            + ". Provide them as environment variables.");
        }
    }

    private static boolean isLocal(ConfigurableEnvironment environment) {
        return Arrays.stream(environment.getActiveProfiles()).anyMatch("local"::equals)
                || Arrays.stream(environment.getDefaultProfiles()).anyMatch("local"::equals);
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
