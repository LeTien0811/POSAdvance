package com.posadvance.platform.inventory.internal.inventory.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_balances", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_store_product_balance", columnNames = { "store_id", "merchant_product_id" })
}, indexes = {
        @Index(name = "idx_balance_merchant_store", columnList = "merchant_id, store_id"),
        @Index(name = "idx_balance_product", columnList = "merchant_product_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryBalance {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "balance_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    @Builder.Default
    @Column(name = "on_hand_qty", nullable = false, precision = 19, scale = 4)
    private BigDecimal onHandQty = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "average_unit_cost", nullable = false, precision = 19, scale = 4)
    private BigDecimal averageUnitCost = BigDecimal.ZERO;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
