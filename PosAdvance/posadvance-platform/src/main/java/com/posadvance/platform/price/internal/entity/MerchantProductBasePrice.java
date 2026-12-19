package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import com.posadvance.platform.price.internal.enums.CostPricingMethod;
import com.posadvance.platform.price.internal.enums.PricingMode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "merchant_product_base_prices", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uq_merchant_base_price_unit",
                columnNames = { "merchant_id", "product_id", "unit_code" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Giá gốc cấp Merchant cho sản phẩm - Step 2 V2
public class MerchantProductBasePrice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "merchant_product_base_price_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    /**
     * Khóa canonical Đợt 4 (V5_145): product_id + unit_code. Cột
     * merchant_product_id giữ song song giai đoạn chuyển đổi (cùng giá
     * trị product_id khi ghi mới), Commit 2a chuyển caller đọc, commit
     * dọn gỡ cột cũ. NOT NULL ở DB chỉ đặt khi dữ liệu sạch (gate
     * V5_145) nên entity không khai nullable=false.
     */
    @Column(name = "product_id")
    private String productId;

    @Column(name = "unit_code", length = 32)
    private String unitCode;

    @Column(name = "base_sale_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal baseSalePrice;

    @Builder.Default
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "VND";

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "pricing_mode", nullable = false, length = 32)
    private PricingMode pricingMode = PricingMode.MANUAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "cost_pricing_method", length = 32)
    private CostPricingMethod costPricingMethod;

    @Column(name = "cost_pricing_value", precision = 9, scale = 4)
    private BigDecimal costPricingValue;

    @Column(name = "rounding_increment", precision = 19, scale = 4)
    private BigDecimal roundingIncrement;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 16)
    private String status = "ACTIVE";

    @Column(name = "updated_by_membership_id")
    private String updatedByMembershipId;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
