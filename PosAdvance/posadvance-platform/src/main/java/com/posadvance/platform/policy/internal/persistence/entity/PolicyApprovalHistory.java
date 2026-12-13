package com.posadvance.platform.policy.internal.persistence.entity;

import com.posadvance.platform.policy.api.enums.PolicyApprovalDecision;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable log of approval / rejection decisions for a PolicyVersion.
 */
@Entity
@org.hibernate.annotations.Immutable
@Table(name = "policy_approval_history", schema = "policy_schema", indexes = {
        @Index(name = "idx_policy_approval_ver_time", columnList = "version_id, decided_at DESC"),
        @Index(name = "idx_policy_approval_actor", columnList = "actor_id, decided_at DESC")
})
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyApprovalHistory implements Persistable<UUID> {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "approval_id", nullable = false, updatable = false)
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

    @Column(name = "version_id", nullable = false, updatable = false)
    private UUID versionId;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 32, updatable = false)
    private PolicyApprovalDecision decision;

    @Column(name = "reason", columnDefinition = "TEXT", updatable = false)
    private String reason;

    @Column(name = "approved_content_hash", nullable = false, length = 128, updatable = false)
    private String approvedContentHash;

    @CreationTimestamp
    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt;
    @PreUpdate
    @PreRemove
    void preventHistoryMutation() {
        throw new UnsupportedOperationException("Policy history is append-only");
    }
}
