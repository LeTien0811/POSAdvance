package com.posadvance.platform.policy.internal.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Append-only audit log for Policy mutations and lifecycle events.
 */
@Entity
@org.hibernate.annotations.Immutable
@Table(name = "policy_audit_event", schema = "policy_schema", indexes = {
        @Index(name = "idx_policy_audit_policy_time", columnList = "policy_id, occurred_at DESC"),
        @Index(name = "idx_policy_audit_ver_time", columnList = "version_id, occurred_at DESC"),
        @Index(name = "idx_policy_audit_assign_time", columnList = "assignment_id, occurred_at DESC"),
        @Index(name = "idx_policy_audit_event_time", columnList = "event_type, occurred_at DESC")
})
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyAuditEvent implements Persistable<UUID> {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "audit_id", nullable = false, updatable = false)
    private UUID id;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @PrePersist
    void prePersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNewEntity = false;
    }

    @Column(name = "policy_id", nullable = false, updatable = false)
    private UUID policyId;

    @Column(name = "version_id", updatable = false)
    private UUID versionId;

    @Column(name = "assignment_id", updatable = false)
    private UUID assignmentId;

    @Column(name = "event_type", nullable = false, length = 64, updatable = false)
    private String eventType;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_data", columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> beforeData;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_data", columnDefinition = "jsonb", updatable = false)
    private Map<String, Object> afterData;

    @Column(name = "reason", columnDefinition = "TEXT", updatable = false)
    private String reason;

    @CreationTimestamp
    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;
    @PreUpdate
    @PreRemove
    void preventHistoryMutation() {
        throw new UnsupportedOperationException("Policy history is append-only");
    }
}
