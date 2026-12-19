package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.posadvance.platform.price.internal.enums.CostPricingMethod;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "scheduled_product_pricings", schema = "catalog_schema", indexes = {
        @Index(name = "idx_scheduled_pricing_lookup", columnList = "merchant_id, merchant_product_id, status"),
        @Index(name = "idx_scheduled_pricing_time", columnList = "starts_at, ends_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Lịch giá có thời hạn áp dụng (Scheduled Pricing) - Step 2 V2
public class ScheduledProductPricing {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "pricing_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id")
    private String storeId;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    /** Khóa canonical Đợt 4 (V5_145), xem MerchantProductBasePrice. */
    @Column(name = "product_id")
    private String productId;

    @Column(name = "unit_code", length = 32)
    private String unitCode;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "pricing_mode", nullable = false, length = 32)
    private PricingMode pricingMode = PricingMode.MANUAL;

    @Column(name = "base_sale_price", precision = 19, scale = 4)
    private BigDecimal baseSalePrice;

    @Enumerated(EnumType.STRING)
    @Column(name = "cost_pricing_method", length = 32)
    private CostPricingMethod costPricingMethod;

    @Column(name = "cost_pricing_value", precision = 9, scale = 4)
    private BigDecimal costPricingValue;

    @Column(name = "rounding_increment", precision = 19, scale = 4)
    private BigDecimal roundingIncrement;

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalDateTime endsAt;

    /**
     * Cột TIMESTAMPTZ song song (V5_145, dữ liệu cũ Asia/Ho_Chi_Minh).
     * Đường ghi hiện hữu ghi cả hai; entity chuyển hẳn sang cột tz ở
     * Commit 2a, cột LocalDateTime gỡ ở commit dọn.
     */
    @Column(name = "starts_at_tz")
    private java.time.OffsetDateTime startsAtTz;

    @Column(name = "ends_at_tz")
    private java.time.OffsetDateTime endsAtTz;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PricingStatus status = PricingStatus.DRAFT;

    @Column(name = "created_by_membership_id")
    private String createdByMembershipId;

    @Column(name = "updated_by_membership_id")
    private String updatedByMembershipId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
