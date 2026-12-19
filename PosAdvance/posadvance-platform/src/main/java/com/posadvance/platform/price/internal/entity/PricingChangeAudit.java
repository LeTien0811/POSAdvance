package com.posadvance.platform.price.internal.entity;

import java.math.BigDecimal;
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
 * Audit append-only cho mọi thay đổi giá tenant (bảng
 * catalog_schema.pricing_change_audit, V5_145 Đợt 4). Ghi cùng
 * transaction với thay đổi giá; trigger DB chặn UPDATE/DELETE.
 * Khóa theo (merchantId, productId, unitCode) canonical, không chứa
 * dữ liệu tenant khác.
 */
@Entity
@Table(name = "pricing_change_audit", schema = "catalog_schema")
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PricingChangeAudit {

    @Id
    @Column(name = "audit_id")
    private String auditId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id")
    private String storeId;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(name = "unit_code", nullable = false, length = 32)
    private String unitCode;

    /** MERCHANT_BASE/STORE_BASE/MERCHANT_SCHEDULED/STORE_SCHEDULED. */
    @Column(name = "price_tier", nullable = false, length = 32)
    private String priceTier;

    /** CREATE/UPDATE/ACTIVATE/CANCEL/EARLY_STOP/BULK/DELETE. */
    @Column(name = "action", nullable = false, length = 32)
    private String action;

    @Column(name = "actor_membership_id")
    private String actorMembershipId;

    @Column(name = "context_type", length = 16)
    private String contextType;

    @Column(name = "context_id")
    private String contextId;

    @Column(name = "old_price", precision = 19, scale = 4)
    private BigDecimal oldPrice;

    @Column(name = "new_price", precision = 19, scale = 4)
    private BigDecimal newPrice;

    @Builder.Default
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "VND";

    @Column(name = "starts_at")
    private OffsetDateTime startsAt;

    @Column(name = "ends_at")
    private OffsetDateTime endsAt;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "correlation_id")
    private String correlationId;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private OffsetDateTime createdAt;
}
