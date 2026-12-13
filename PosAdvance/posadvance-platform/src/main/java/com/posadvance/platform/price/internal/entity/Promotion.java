package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;

import java.time.LocalDateTime;

@Entity
@Table(name = "promotions", schema = "catalog_schema", indexes = {
        @Index(name = "idx_promotions_merchant_status", columnList = "merchant_id, status"),
        @Index(name = "idx_promotions_time", columnList = "starts_at, ends_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Chương trình khuyến mãi (Promotion) - Step 2 V2
public class Promotion {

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

    @Column(name = "starts_at", nullable = false)
    private LocalDateTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalDateTime endsAt;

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
}
