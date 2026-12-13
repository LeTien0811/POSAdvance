package com.posadvance.platform.price.internal.entity;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "promotion_items", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(columnNames = { "promotion_id", "merchant_product_id" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Sản phẩm trong chương trình khuyến mãi - Step 2 V2
public class PromotionItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "promotion_item_id")
    private String id;

    @Column(name = "promotion_id", nullable = false)
    private String promotionId;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    @Enumerated(EnumType.STRING)
    @Column(name = "pricing_method", nullable = false, length = 32)
    private PromotionPricingMethod pricingMethod;

    @Column(name = "value", nullable = false, precision = 19, scale = 4)
    private BigDecimal value;

    @Builder.Default
    @Column(name = "min_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal minQuantity = BigDecimal.ONE;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
