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
                select endpoint, request_hash, response_status, response_body::text as body
                  from idempotency_key
                 where user_id = ? and key = ? and response_status is not null
                """,
                (rs, rowNum) -> new StoredResponse(
                        rs.getString("endpoint"),
                        rs.getString("request_hash"),
                        rs.getInt("response_status"),
                        rs.getString("body")),
                userId,
                key);
        return rows.stream().findFirst();
    }

    @Override
    public boolean reserve(UUID userId, String key, String endpoint, String requestHash) {
        int inserted = jdbcTemplate.update(
                """
                insert into idempotency_key (user_id, key, endpoint, request_hash)
                values (?, ?, ?, ?)
                on conflict (user_id, key) do nothing
                """,
                userId,
                key,
                endpoint,
                requestHash);
        return inserted == 1;
    }

    @Override
    public void complete(UUID userId, String key, StoredResponse response) {
        String body = response.body() == null || response.body().isBlank() ? null : response.body();
        jdbcTemplate.update(
                """
                update idempotency_key
                   set response_status = ?, response_body = ?::jsonb
                 where user_id = ? and key = ?
                """,
                response.status(),
                body,
                userId,
                key);
    }

    @Override
    public void release(UUID userId, String key) {
        jdbcTemplate.update(
                """
                delete from idempotency_key
                 where user_id = ? and key = ? and response_status is null
                """,
                userId,
                key);
    }
}
