package com.medicare.audit.domain;

import com.medicare.auth.domain.User;
import jakarta.persistence.*;
import java.time.Instant;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "audit_events")
public class AuditEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private User actor;

    @Column(nullable = false, length = 80)
    private String action;

    @Column(name = "target_type", nullable = false, length = 40)
    private String targetType;

    @Column(name = "target_id")
    private Long targetId;

    @Column(nullable = false, length = 32)
    private String outcome;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AuditEvent() {}

    /** Supply server-defined event codes and an independent correlation ID only. */
    public AuditEvent(User actor, String action, String targetType, Long targetId,
                      String outcome, String correlationId) {
        this.actor = actor;
        this.action = identifier(action, "Action", 80);
        this.targetType = identifier(targetType, "Target type", 40);
        this.targetId = targetId;
        this.outcome = identifier(outcome, "Outcome", 32);
        this.correlationId = identifier(correlationId, "Correlation ID", 64);
    }

    private static String identifier(String value, String field, int limit) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        String trimmed = value.strip();
        if (trimmed.length() > limit || !trimmed.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("Invalid " + field);
        }
        return trimmed;
    }

    public Long id() { return id; }
    public User actor() { return actor; }
    public String action() { return action; }
    public String targetType() { return targetType; }
    public Long targetId() { return targetId; }
    public String outcome() { return outcome; }
    public String correlationId() { return correlationId; }
    public Instant createdAt() { return createdAt; }
}
