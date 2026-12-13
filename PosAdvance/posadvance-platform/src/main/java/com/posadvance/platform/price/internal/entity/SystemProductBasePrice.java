package com.posadvance.platform.price.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "system_product_base_prices", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(columnNames = { "product_id" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
// Giá gốc hệ thống cho mẫu sản phẩm - Step 2 V2
public class SystemProductBasePrice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "system_product_base_price_id")
    private String id;

    @Column(name = "product_id", nullable = false, unique = true)
    private String productId;

    @Column(name = "base_sale_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal baseSalePrice;

    @Builder.Default
    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode = "VND";

    @Builder.Default
    @Column(name = "status", nullable = false, length = 16)
    private String status = "ACTIVE";

    @Column(name = "updated_by_system_user_id")
    private String updatedBySystemUserId;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
