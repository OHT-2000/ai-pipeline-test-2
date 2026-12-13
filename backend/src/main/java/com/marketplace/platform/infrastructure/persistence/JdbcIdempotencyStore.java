package com.marketplace.platform.infrastructure.persistence;

import com.marketplace.platform.domain.IdempotencyStore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL adapter for the {@code idempotency_key} table (RULE-105, DB-026).
 */
@Repository
public class JdbcIdempotencyStore implements IdempotencyStore {

    private final JdbcTemplate jdbcTemplate;

    public JdbcIdempotencyStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Optional<StoredResponse> find(UUID userId, String key) {
        List<StoredResponse> rows = jdbcTemplate.query(
                """
                select request_hash, response_status, response_body::text as body
                  from idempotency_key
                 where user_id = ? and key = ?
                """,
                (rs, rowNum) -> new StoredResponse(
                        rs.getString("request_hash"),
                        rs.getInt("response_status"),
                        rs.getString("body")),
                userId,
                key);
        return rows.stream().findFirst();
    }

    @Override
    public void save(UUID userId, String key, String endpoint, StoredResponse response) {
        jdbcTemplate.update(
                """
                insert into idempotency_key
                       (user_id, key, endpoint, request_hash, response_status, response_body)
                values (?, ?, ?, ?, ?, ?::jsonb)
                on conflict (user_id, key) do nothing
                """,
                userId,
                key,
                endpoint,
                response.requestHash(),
                response.status(),
                response.body());
    }
}
