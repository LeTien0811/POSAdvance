package com.posadvance.platform.category.internal.entity;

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
 * Audit append-only cho mọi mutation Category (bảng
 * category_schema.category_change_audit, V5_137). Ghi cùng transaction
 * với mutation; trigger DB chặn UPDATE/DELETE. before/after là JSON
 * snapshot metadata Category, không chứa dữ liệu tenant khác.
 */
@Entity
@Table(name = "category_change_audit", schema = "category_schema")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CategoryChangeAudit {

    @Id
    @Column(name = "audit_id")
    private String auditId;

    @Column(name = "actor_membership_id")
    private String actorMembershipId;

    /** SYSTEM hoặc CUSTOMER (CHECK ở DB). */
    @Column(name = "actor_domain", nullable = false, length = 16)
    private String actorDomain;

    @Column(name = "context_type", length = 16)
    private String contextType;

    @Column(name = "context_id")
    private String contextId;

    /** CREATE/UPDATE/COPY_CUSTOMIZE/STATUS_CHANGE/REPLACE_AND_INACTIVATE. */
    @Column(name = "action", nullable = false, length = 32)
    private String action;

    @Column(name = "category_id", nullable = false)
    private String categoryId;

    @Column(name = "replacement_category_id")
    private String replacementCategoryId;

    @Column(name = "moved_product_count")
    private Integer movedProductCount;

    /** Số mẫu sản phẩm đã chuyển khi thay thế danh mục hệ thống (V5_139). */
    @Column(name = "moved_template_count")
    private Integer movedTemplateCount;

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
