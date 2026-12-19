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
 * Audit append-only cho mutation Product (bang
 * product_schema.product_change_audit, V5_143). Ghi cung transaction
 * voi mutation; trigger DB chan UPDATE/DELETE. before/after la JSON
 * snapshot metadata Product; mau SYSTEM merchantId null, khong chua
 * du lieu tenant nao.
 */
@Entity
@Table(name = "product_change_audit", schema = "product_schema")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductChangeAudit {

    @Id
    @Column(name = "audit_id")
    private String auditId;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(name = "merchant_id")
    private String merchantId;

    @Column(name = "actor_membership_id")
    private String actorMembershipId;

    /** SYSTEM hoac CUSTOMER (CHECK o DB). */
    @Column(name = "actor_domain", nullable = false, length = 16)
    private String actorDomain;

    @Column(name = "context_type", length = 16)
    private String contextType;

    @Column(name = "context_id")
    private String contextId;

    /** CREATE/ADOPT/UPDATE/STATUS/UOM_*/STORE_SETTING/IMAGE (CHECK o DB). */
    @Column(name = "action", nullable = false, length = 32)
    private String action;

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
