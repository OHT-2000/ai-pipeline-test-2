package com.marketplace.platform.infrastructure.persistence;

import com.marketplace.platform.domain.DatabaseHealthPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Database reachability probe backed by a trivial query (FR-102).
 */
@Repository
public class JdbcDatabaseHealthAdapter implements DatabaseHealthPort {

    private static final Logger LOG = LoggerFactory.getLogger(JdbcDatabaseHealthAdapter.class);

    private final JdbcTemplate jdbcTemplate;

    public JdbcDatabaseHealthAdapter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean isReachable() {
        try {
            Integer result = jdbcTemplate.queryForObject("select 1", Integer.class);
            return result != null && result == 1;
        } catch (RuntimeException ex) {
            LOG.debug("Database health probe failed", ex);
            return false;
        }
    }
}
