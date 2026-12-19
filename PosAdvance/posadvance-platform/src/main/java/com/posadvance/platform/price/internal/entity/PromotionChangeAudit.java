package com.posadvance.platform.price.internal.entity;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Audit append-only cho mọi thay đổi chương trình khuyến mãi (bảng
 * catalog_schema.promotion_change_audit, V5_147 Đợt 5 Commit 1).
 * Ghi cùng transaction với thay đổi ở Commit 2b; trigger DB chặn
 * UPDATE/DELETE. before/after là snapshot JSON của chương trình,
 * không chứa dữ liệu của Chuỗi Kinh Doanh khác.
 */
@Entity
@Table(name = "promotion_change_audit", schema = "catalog_schema")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionChangeAudit {

    @Id
    @Column(name = "audit_id")
    private String auditId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "promotion_id", nullable = false)
    private String promotionId;

    /** CREATE/UPDATE/PUBLISH/CANCEL/CLONE/DELETE_DRAFT. */
    @Column(name = "action", nullable = false, length = 32)
    private String action;

    @Column(name = "actor_membership_id")
    private String actorMembershipId;

    @Column(name = "context_type", length = 16)
    private String contextType;

    @Column(name = "context_id")
    private String contextId;

    @Column(name = "before_snapshot", columnDefinition = "TEXT")
    private String beforeSnapshot;

    @Column(name = "after_snapshot", columnDefinition = "TEXT")
    private String afterSnapshot;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "correlation_id")
    private String correlationId;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime createdAt;
}
