package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Lượt dùng khuyến mãi đã chốt (claim) kèm ngân sách còn lại tại thời điểm
 * chốt, phục vụ snapshot/hoàn trả bù trừ (DEC-08). releasedAmount theo dõi
 * phần đã hoàn khi trả một phần; chi tiết từng lần ở PromotionClaimRelease.
 */
@Entity
@Table(name = "promotion_claims", schema = "catalog_schema",
        uniqueConstraints = @UniqueConstraint(name = "uk_promotion_claim_source",
                columnNames = {"promotion_id", "source_type", "source_id"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PromotionClaim {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "promotion_claim_id")
    private String id;

    @Column(name = "promotion_id", nullable = false)
    private String promotionId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "source_type", nullable = false, length = 32)
    private String sourceType;

    @Column(name = "source_id", nullable = false)
    private String sourceId;

    @Column(name = "discount_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal discountAmount;

    /** Phần ngân sách đã hoàn do trả hàng một phần/toàn bộ; không vượt discountAmount. */
    @Builder.Default
    @Column(name = "released_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal releasedAmount = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 20)
    private String status = "CLAIMED";

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
