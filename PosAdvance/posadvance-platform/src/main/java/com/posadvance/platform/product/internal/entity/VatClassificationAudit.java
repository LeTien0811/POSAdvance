package com.posadvance.platform.product.internal.entity;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Audit append-only (bang product_schema.vat_classification_audit, V5_142), ghi cung
 * transaction voi mutation o Commit 2a/2b; trigger DB chan
 * UPDATE/DELETE. Snapshot chi gom metadata cua chinh ban ghi.
 */
@Entity
@Table(name = "vat_classification_audit", schema = "product_schema")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VatClassificationAudit {

    @Id
    @Column(name = "audit_id")
    private String auditId;

    @Column(name = "actor_membership_id")
    private String actorMembershipId;

    /** SYSTEM hoac CUSTOMER (CHECK o DB). */
    @Column(name = "actor_domain", nullable = false, length = 16)
    private String actorDomain;

    @Column(name = "context_type", length = 16)
    private String contextType;

    @Column(name = "context_id")
    private String contextId;

    @Column(name = "merchant_id")
    private String merchantId;

    /** CREATE/UPDATE/STATUS_CHANGE. */
    @Column(name = "action", nullable = false, length = 32)
    private String action;

    @Column(name = "entity_code", nullable = false, length = 32)
    private String entityCode;

    @Column(name = "source", nullable = false, length = 16)
    private String source;

    @Column(name = "reason", length = 500)
    private String reason;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_state", nullable = false, columnDefinition = "jsonb")
    private String beforeState;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_state", nullable = false, columnDefinition = "jsonb")
    private String afterState;

    @Column(name = "correlation_id")
    private String correlationId;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime createdAt;
}
