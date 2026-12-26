package io.github.huahill.flowkit.springjdbc;

import io.github.huahill.flowkit.contracts.audit.AuditEvent;
import io.github.huahill.flowkit.contracts.audit.AuditMetadataRedactor;
import io.github.huahill.flowkit.contracts.audit.AuditSink;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.util.UUID;

/** Appends redacted audit metadata in the same JDBC transaction as the operation. */
public final class JdbcAuditSink implements AuditSink {

    private final JdbcTemplate jdbcTemplate;
    private final JdbcIamTables tables;
    private final UuidStorage uuidStorage;
    private final AuditMetadataRedactor redactor;
    private final JsonMapper json = JsonMapper.builder().build();

    public JdbcAuditSink(JdbcTemplate jdbcTemplate, String tablePrefix, UuidStorage uuidStorage,
                         AuditMetadataRedactor redactor) {
        this.jdbcTemplate = jdbcTemplate;
        this.tables = new JdbcIamTables(tablePrefix);
        this.uuidStorage = uuidStorage;
        this.redactor = redactor;
    }

    @Override
    public void append(AuditEvent event) {
        jdbcTemplate.update("""
                        INSERT INTO %s
                            (id, actor_user_id, action_code, target_type, target_id, outcome,
                             occurred_at, correlation_id, metadata)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, %s)
                        """.formatted(tables.audit(), uuidStorage == UuidStorage.NATIVE ? "CAST(? AS JSONB)" : "?"),
                uuidStorage.parameter(UUID.randomUUID()), actorParameter(event.actorSubject()), event.actionCode(),
                event.targetType(), event.targetId(), event.outcome().name(),
                Timestamp.from(event.occurredAt()), event.correlationId(),
                json.writeValueAsString(redactor.redact(event.metadata())));
    }

    private Object actorParameter(String actorSubject) {
        if (uuidStorage == UuidStorage.NATIVE) {
            return uuidStorage.parameter(UUID.fromString(actorSubject));
        }
        return actorSubject;
    }
}
