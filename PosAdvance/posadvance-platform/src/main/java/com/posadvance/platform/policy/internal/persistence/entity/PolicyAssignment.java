package com.posadvance.platform.policy.internal.persistence.entity;

import com.posadvance.platform.policy.api.enums.PolicyAssignmentStatus;
import com.posadvance.platform.policy.api.enums.PolicyBindingMode;
import com.posadvance.platform.policy.api.enums.PolicyTargetScope;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * Assigns a Policy to a target Merchant or Store scope.
 */
@Entity
@Table(name = "policy_assignment", schema = "policy_schema", indexes = {
        @Index(name = "idx_policy_assign_merchant_scope", columnList = "merchant_id, target_scope, target_store_id, status"),
        @Index(name = "idx_policy_assign_policy", columnList = "policy_id, status"),
        @Index(name = "idx_policy_assign_pinned_ver", columnList = "pinned_version_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyAssignment implements Persistable<UUID> {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "assignment_id", nullable = false, updatable = false)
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

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private UUID merchantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_scope", nullable = false, length = 32, updatable = false)
    private PolicyTargetScope targetScope;

    @Column(name = "target_store_id", updatable = false)
    private UUID targetStoreId;

    @Enumerated(EnumType.STRING)
    @Column(name = "binding_mode", nullable = false, length = 32)
    @Builder.Default
    private PolicyBindingMode bindingMode = PolicyBindingMode.FOLLOW_PUBLISHED;

    @Column(name = "pinned_version_id")
    private UUID pinnedVersionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private PolicyAssignmentStatus status = PolicyAssignmentStatus.ENABLED;

    @Column(name = "effective_from")
    private Instant effectiveFrom;

    @Column(name = "effective_to")
    private Instant effectiveTo;

    @Version
    @Column(name = "revision", nullable = false)
    @Builder.Default
    private long revision = 0;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by")
    private UUID revokedBy;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;
}
