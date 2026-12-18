package com.marketplace.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Tag("feature-001")
@Testcontainers
@DisplayName("AC-005: Flyway applies the baseline exactly once")
class FlywayMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("marketplace")
            .withUsername("marketplace")
            .withPassword("marketplace");

    @Test
    @DisplayName("AC-005: migrations apply from an empty database and a second run applies none")
    void migrations_applyOnceAndSecondRunIsNoOp() throws Exception {
        Flyway flyway = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load();
        flyway.clean();

        flyway.migrate();

        assertThat(historyVersions()).containsExactly("001", "002", "003", "004", "005", "006", "007", "008",
                "009", "010", "011", "012", "013");
        assertThat(flyway.info().applied()).hasSize(13);
        assertThat(flyway.info().pending()).isEmpty();

        flyway.migrate();

        assertThat(historyVersions()).containsExactly("001", "002", "003", "004", "005", "006", "007", "008",
                "009", "010", "011", "012", "013");
        assertThat(flyway.info().applied()).hasSize(13);
    }

    @Test
    @DisplayName("Demo seed loads only when its Flyway location is configured")
    void demoSeed_loadsWhenConfigured() throws Exception {
        Flyway flyway = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration", "classpath:db/demo")
                .cleanDisabled(false)
                .load();
        flyway.clean();
        flyway.migrate();

        assertThat(count("select count(*) from app_user where email like '%@demo.marketplace'"))
                .isEqualTo(6);
        assertThat(count("select count(*) from listing")).isEqualTo(11);
        assertThat(count("select count(*) from marketplace_order")).isEqualTo(4);
        assertThat(count("select count(*) from audit_log where metadata->>'source' = 'demo-seed'"))
                .isEqualTo(3);

        flyway.migrate();
        assertThat(count("select count(*) from app_user where email like '%@demo.marketplace'"))
                .isEqualTo(6);
    }

    @Test
    @DisplayName("AC-005: the baseline tables and append-only trigger exist")
    void baselineTablesAndTrigger_exist() throws Exception {
        Flyway flyway = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load();
        flyway.clean();
        flyway.migrate();

        assertThat(tableNames()).contains("audit_log", "idempotency_key", "scheduled_job_run",
                "metric_daily");

        try (Connection connection = connection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("insert into audit_log (action) values ('test')");
            assertThatThrownBy(() -> statement.executeUpdate("update audit_log set action = 'changed'"))
                    .isInstanceOf(SQLException.class)
                    .hasMessageContaining("append-only");
        }
    }

    private static List<String> historyVersions() throws SQLException {
        List<String> versions = new ArrayList<>();
        try (Connection connection = connection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(
                        "select version from flyway_schema_history where success order by installed_rank")) {
            while (resultSet.next()) {
                versions.add(resultSet.getString(1));
            }
        }
        return versions;
    }

    private static long count(String sql) throws SQLException {
        try (Connection connection = connection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }

    private static List<String> tableNames() throws SQLException {
        List<String> tables = new ArrayList<>();
        try (Connection connection = connection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(
                        "select table_name from information_schema.tables where table_schema = 'public'")) {
            while (resultSet.next()) {
                tables.add(resultSet.getString(1));
            }
        }
        return tables;
    }

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
