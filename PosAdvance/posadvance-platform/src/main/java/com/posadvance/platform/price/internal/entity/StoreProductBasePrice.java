package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "store_product_base_prices", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uq_store_base_price_unit",
                columnNames = { "merchant_id", "store_id", "product_id", "unit_code" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Giá gốc cấp Store ghi đè cho sản phẩm - Step 2 V2
public class StoreProductBasePrice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "store_product_base_price_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    /** Khóa canonical Đợt 4 (V5_145), xem MerchantProductBasePrice. */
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
