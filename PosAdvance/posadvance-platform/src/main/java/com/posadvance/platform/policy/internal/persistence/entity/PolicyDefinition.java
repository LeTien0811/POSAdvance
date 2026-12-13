package com.posadvance.platform.policy.internal.persistence.entity;

import com.posadvance.platform.policy.api.enums.PolicyKind;
import com.posadvance.platform.policy.api.enums.PolicyMergeStrategy;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.data.domain.Persistable;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Represents the identity, ownership, and merge semantics of a Policy.
 */
@Entity
@Table(name = "policy_definition", schema = "policy_schema", indexes = {
        @Index(name = "idx_policy_def_lookup", columnList = "owner_scope, owner_id, policy_code"),
        @Index(name = "idx_policy_def_code", columnList = "policy_code"),
        @Index(name = "idx_policy_def_source", columnList = "source_policy_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyDefinition implements Persistable<UUID> {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "policy_id", nullable = false, updatable = false)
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

    @Column(name = "policy_code", nullable = false, length = 128)
    private String policyCode;

    @Column(name = "rule_type_code", nullable = false, length = 128)
    private String ruleTypeCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "policy_kind", nullable = false, length = 32)
    private PolicyKind policyKind;

    @Enumerated(EnumType.STRING)
    @Column(name = "owner_scope", nullable = false, length = 32)
    private PolicyOwnerScope ownerScope;

    @Column(name = "owner_id")
    private UUID ownerId; // Doanh nghiep chu cua policy

    @Column(name = "created_by", nullable = false)
    private UUID createdBy; // Nguoi tao System hoac Merchant

    @Column(name = "source_policy_id")
    private UUID sourcePolicyId;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "merge_strategy", nullable = false, length = 32)
    private PolicyMergeStrategy mergeStrategy;

    @Column(name = "mandatory", nullable = false)
    @Builder.Default
    private boolean mandatory = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
