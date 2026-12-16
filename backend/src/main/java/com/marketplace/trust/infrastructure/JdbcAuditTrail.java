package com.marketplace.trust.infrastructure;

import com.marketplace.trust.domain.AuditEntry;
import com.marketplace.trust.domain.AuditTrail;
import java.sql.Timestamp;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/**
 * Append-only audit writer used by every moderation use case (RULE-1004, RULE-405).
 */
@Repository
public class JdbcAuditTrail implements AuditTrail {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JdbcAuditTrail(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public void append(AuditEntry entry) {
        jdbc.update("""
                INSERT INTO audit_log (actor_id, actor_roles, action, target_type, target_id, reason_code,
                    metadata, correlation_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                """, entry.actorId(), entry.actorRoles(), entry.action(), entry.targetType(), entry.targetId(),
                entry.reasonCode(), metadata(entry.metadata()), entry.correlationId(),
                Timestamp.from(entry.createdAt()));
    }

    private String metadata(Map<String, Object> metadata) {
        return objectMapper.writeValueAsString(metadata == null ? Map.of() : metadata);
    }
}
