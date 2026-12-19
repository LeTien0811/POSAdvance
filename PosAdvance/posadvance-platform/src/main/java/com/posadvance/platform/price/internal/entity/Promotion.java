package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Entity
@Table(name = "promotions", schema = "catalog_schema", indexes = {
        @Index(name = "idx_promotions_merchant_status", columnList = "merchant_id, status"),
        @Index(name = "idx_promotions_merchant_status_time",
                columnList = "merchant_id, status, starts_at_tz, ends_at_tz")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Chương trình khuyến mãi (Promotion) - Step 2 V2,
// chuẩn hóa Đợt 5 Commit 1 (V5_147): Instant/TIMESTAMPTZ canonical.
public class Promotion {

    /** Múi giờ dữ liệu khuyến mãi cũ (quyết định Owner Đợt 5). */
    public static final ZoneId PROMOTION_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "promotion_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "description", length = 500)
    private String description;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "scope_type", nullable = false, length = 32)
    private PromotionScopeType scopeType = PromotionScopeType.MERCHANT;

    /**
     * Mốc bắt đầu canonical (Đợt 5 Commit 1): Instant trên cột
     * TIMESTAMPTZ {@code starts_at_tz} (V5_147 backfill từ giờ tường
     * Asia/Ho_Chi_Minh, gate NOT NULL khi dữ liệu sạch). Cột cũ
     * {@code starts_at} giữ ở DB tới commit dọn nhưng entity không
     * dual-write cột cũ. Khoảng hiệu lực nửa mở {@code [startsAt, endsAt)}.
     */
    @Column(name = "starts_at_tz")
    private Instant startsAt;

    /** Mốc kết thúc canonical, xem {@link #startsAt}. */
    @Column(name = "ends_at_tz")
    private Instant endsAt;

    /**
     * Chương trình khuyến mãi tập trung (ngoại lệ trần giảm 50%,
     * Nghị định 81): true bắt buộc kèm {@link #legalReference},
     * DB CHECK ck_promotions_concentrated_legal (V5_147).
     */
    @Builder.Default
    @Column(name = "concentrated_program", nullable = false)
    private boolean concentratedProgram = false;

    /** Căn cứ pháp lý của chương trình tập trung, tối đa 500 ký tự. */
    @Column(name = "legal_reference", length = 500)
    private String legalReference;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PromotionStatus status = PromotionStatus.DRAFT;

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

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "conflict_policy", nullable = false, length = 24)
    private PromotionConflictPolicy conflictPolicy = PromotionConflictPolicy.BEST_PRICE;

    @Builder.Default
    @Column(name = "priority", nullable = false)
    private Integer priority = 0;

    /** Ngân sách khuyến mãi tối đa; null = không giới hạn ngân sách. */
    @Column(name = "budget_amount", precision = 19, scale = 2)
    private java.math.BigDecimal budgetAmount;

    @Builder.Default
    @Column(name = "budget_claimed_amount", nullable = false, precision = 19, scale = 2)
    private java.math.BigDecimal budgetClaimedAmount = java.math.BigDecimal.ZERO;

    @Column(name = "stacking_group", length = 64)
    private String stackingGroup;

    // --- Chuyển đổi biên DTO legacy (giờ tường Asia/Ho_Chi_Minh) ---

    /** Giờ tường Asia/Ho_Chi_Minh của mốc bắt đầu (DTO hiện hữu). */
    public LocalDateTime startsAtLocal() {
        return toLocal(startsAt);
    }

    /** Giờ tường Asia/Ho_Chi_Minh của mốc kết thúc (DTO hiện hữu). */
    public LocalDateTime endsAtLocal() {
        return toLocal(endsAt);
    }

    public static Instant toInstant(LocalDateTime local) {
        return local == null ? null : local.atZone(PROMOTION_ZONE).toInstant();
    }

    public static LocalDateTime toLocal(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, PROMOTION_ZONE);
    }
}
