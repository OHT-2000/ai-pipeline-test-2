package com.marketplace.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Shared PostgreSQL container for FEAT-001 integration tests.
 */
public final class PostgresTestSupport {

    private static final PostgreSQLContainer<?> CONTAINER =
            new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("marketplace")
                    .withUsername("marketplace")
                    .withPassword("marketplace");

    static {
        CONTAINER.start();
    }

    private PostgresTestSupport() {
    }

    public static PostgreSQLContainer<?> container() {
        return CONTAINER;
    }

    public static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", CONTAINER::getJdbcUrl);
        registry.add("spring.datasource.username", CONTAINER::getUsername);
        registry.add("spring.datasource.password", CONTAINER::getPassword);
        registry.add("spring.datasource.hikari.connection-timeout", () -> "1000");
    }
}
