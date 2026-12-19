package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.posadvance.platform.price.internal.enums.CostPricingMethod;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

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
// Lịch giá có thời hạn áp dụng (Scheduled Pricing) - Step 2 V2,
// chuẩn hóa Đợt 4 Commit 2a: Instant/TIMESTAMPTZ canonical.
public class ScheduledProductPricing {

    /** Múi giờ dữ liệu lịch giá cũ (quyết định Owner Đợt 4). */
    public static final ZoneId PRICING_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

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

    /**
     * Mốc bắt đầu canonical (Đợt 4 Commit 2a): Instant trên cột
     * TIMESTAMPTZ {@code starts_at_tz} (V5_145 backfill từ giờ tường
     * Asia/Ho_Chi_Minh, V5_146 gate NOT NULL khi dữ liệu sạch).
     * Khoảng hiệu lực nửa mở {@code [startsAt, endsAt)}.
     */
    @Column(name = "starts_at_tz")
    private Instant startsAt;

    /** Mốc kết thúc canonical, xem {@link #startsAt}. */
    @Column(name = "ends_at_tz")
    private Instant endsAt;

    /**
     * Cột cũ {@code starts_at} (LocalDateTime, NOT NULL ở DB) giữ
     * song song tới commit dọn: entity đồng bộ hai chiều với cột tz
     * theo Asia/Ho_Chi_Minh ở setter và {@code @PrePersist/@PreUpdate}
     * nên đường ghi cũ không vỡ NOT NULL và không lệch 7 tiếng.
     * Dòng legacy thiếu tz đọc qua getter canonical suy từ cột này.
     */
    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAtLegacy;

    /** Cột cũ {@code ends_at}, xem {@link #startsAtLegacy}. */
    @Column(name = "ends_at", nullable = false)
    private LocalDateTime endsAtLegacy;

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

    // --- Đồng bộ cột canonical tz <-> cột cũ NOT NULL ---

    /** Instant canonical; dòng legacy thiếu tz suy từ cột cũ. */
    public Instant getStartsAt() {
        return startsAt != null ? startsAt : toInstant(startsAtLegacy);
    }

    public Instant getEndsAt() {
        return endsAt != null ? endsAt : toInstant(endsAtLegacy);
    }

    public void setStartsAt(Instant startsAt) {
        this.startsAt = startsAt;
        this.startsAtLegacy = toLocal(startsAt);
    }

    public void setEndsAt(Instant endsAt) {
        this.endsAt = endsAt;
        this.endsAtLegacy = toLocal(endsAt);
    }

    /** Giờ tường Asia/Ho_Chi_Minh của mốc bắt đầu (DTO/legacy). */
    public LocalDateTime startsAtLocal() {
        return startsAtLegacy != null ? startsAtLegacy : toLocal(startsAt);
    }

    public LocalDateTime endsAtLocal() {
        return endsAtLegacy != null ? endsAtLegacy : toLocal(endsAt);
    }

    /**
     * Builder ghi thẳng field nên đồng bộ lại trước persist/update:
     * canonical thắng khi có, thiếu canonical thì suy từ cột cũ.
     * Không ép NOT NULL unit_code/product_id ở entity (dirty-data
     * gate V5_145/V5_146 quyết định ở DB).
     */
    @PrePersist
    @PreUpdate
    public void syncLegacyColumns() {
        if (startsAt != null) {
            startsAtLegacy = toLocal(startsAt);
        } else {
            startsAt = toInstant(startsAtLegacy);
        }
        if (endsAt != null) {
            endsAtLegacy = toLocal(endsAt);
        } else {
            endsAt = toInstant(endsAtLegacy);
        }
    }

    public static Instant toInstant(LocalDateTime local) {
        return local == null ? null : local.atZone(PRICING_ZONE).toInstant();
    }

    public static LocalDateTime toLocal(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, PRICING_ZONE);
    }
}
