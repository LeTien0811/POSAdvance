package com.posadvance.platform.policy.internal.persistence.entity;

import com.posadvance.platform.policy.api.enums.PolicyLifecycleStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.data.domain.Persistable;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Versioned snapshot of policy configuration and formula parameters.
 * Once PUBLISHED, the configuration and formulas must be immutable.
 */
@Entity
@Table(name = "policy_version", schema = "policy_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_policy_version_policy_no", columnNames = { "policy_id", "version_no" })
}, indexes = {
        @Index(name = "idx_policy_ver_policy_status", columnList = "policy_id, status"),
        @Index(name = "idx_policy_ver_effective", columnList = "policy_id, effective_from, effective_to"),
        @Index(name = "idx_policy_ver_source_ver", columnList = "based_on_source_version_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyVersion implements Persistable<UUID> {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "version_id", nullable = false, updatable = false)
    private UUID id;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNewEntity = false;
    }

    @Column(name = "policy_id", nullable = false)
    private UUID policyId;

    @Version
    @Column(name = "revision", nullable = false)
    private long revision;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    @Column(name = "based_on_source_version_id", nullable = true)
    private UUID basedOnSourceVersionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    @Builder.Default
    private PolicyLifecycleStatus status = PolicyLifecycleStatus.DRAFT;

    @Column(name = "parameter_schema_version", nullable = false)
    @Builder.Default
    private int parameterSchemaVersion = 1;

    @Column(name = "formula_code", length = 128, nullable = true)
    private String formulaCode;

    @Column(name = "formula_version", nullable = true)
    private Integer formulaVersion;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @Column(name = "updated_by", nullable = true)
    private UUID updatedBy;

    @Column(name = "effective_from", nullable = false)
    private Instant effectiveFrom;

    @Column(name = "effective_to", nullable = false)
    private Instant effectiveTo;

    @Column(name = "content_hash", length = 128, nullable = false)
    private String contentHash;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "approved_at", nullable = false)
    private Instant approvedAt;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;

    @Column(name = "source_reference", columnDefinition = "TEXT")
    private String sourceReference;
}
