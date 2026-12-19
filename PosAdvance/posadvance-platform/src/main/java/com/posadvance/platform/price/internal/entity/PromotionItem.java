package com.posadvance.platform.price.internal.entity;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "promotion_items", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_promotion_item_product_unit",
                columnNames = { "promotion_id", "merchant_product_id", "unit_code" })
}, indexes = {
        @Index(name = "idx_promotion_items_product_unit",
                columnList = "merchant_product_id, unit_code")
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

    /**
     * Khóa sản phẩm: caller hiện hữu truyền products.product_id
     * (ProductApi.existsProduct(merchantId, productId)), giữ tên cột
     * legacy tới commit dọn. Kiểu varchar(255).
     */
    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    /**
     * Đơn vị bán áp dụng khuyến mãi (Đợt 5 Commit 1, V5_147):
     * bắt buộc theo quyết định Owner, cấm wildcard NULL; dòng cũ
     * backfill đơn vị cơ sở, NOT NULL gate dữ liệu bẩn ở DB nên
     * entity không ép nullable=false.
     */
    @Column(name = "unit_code", length = 32)
    private String unitCode;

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
