package com.marketplace.platform.infrastructure.persistence;

import javax.sql.DataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Uses JDBC transactions, matching the JdbcTemplate persistence model, so savepoint-based nested
 * transactions are available to telemetry writes.
 */
@Configuration
public class TransactionConfiguration {

    @Bean
    @Primary
    public PlatformTransactionManager transactionManager(DataSource dataSource) {
        JdbcTransactionManager transactionManager = new JdbcTransactionManager(dataSource);
        transactionManager.setNestedTransactionAllowed(true);
        return transactionManager;
    }
}
