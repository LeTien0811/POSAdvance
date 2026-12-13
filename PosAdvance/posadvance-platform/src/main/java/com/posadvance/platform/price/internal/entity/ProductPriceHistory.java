package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "product_price_history", schema = "catalog_schema", indexes = {
        @Index(name = "idx_price_history_product", columnList = "merchant_id, merchant_product_id"),
        @Index(name = "idx_price_history_created", columnList = "created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Lịch sử biến động giá (Price Audit History) - Step 2 V2
public class ProductPriceHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "price_history_id")
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(name = "price_scope", nullable = false, length = 32)
    private PriceScope priceScope;

    @Column(name = "product_id")
    private String productId;

    @Column(name = "merchant_id")
    private String merchantId;

    @Column(name = "store_id")
    private String storeId;

    @Column(name = "merchant_product_id")
    private String merchantProductId;

    @Column(name = "source_pricing_id")
    private String sourcePricingId;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", nullable = false, length = 32)
    private PriceChangeType changeType;

    @Column(name = "old_price", precision = 19, scale = 4)
    private BigDecimal oldPrice;

    @Column(name = "new_price", precision = 19, scale = 4)
    private BigDecimal newPrice;

    @Column(name = "old_config_snapshot", columnDefinition = "TEXT")
    private String oldConfigSnapshot;

    @Column(name = "new_config_snapshot", columnDefinition = "TEXT")
    private String newConfigSnapshot;

    @Column(name = "source_movement_id")
    private String sourceMovementId;

    @Column(name = "source_history_id")
    private String sourceHistoryId;

    @Column(name = "reason", length = 255)
    private String reason;

    @Column(name = "changed_by_membership_id")
    private String changedByMembershipId;

    @Column(name = "effective_at")
    private LocalDateTime effectiveAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
