package com.posadvance.platform.inventory.internal.stock.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "lot_balances", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uq_lot_balances_lot", columnNames = { "lot_id" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LotBalance {

    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Id
    @Column(name = "lot_balance_id", length = 255)
    private String lotBalanceId;

    @Column(name = "merchant_id", nullable = false, length = 255)
    private String merchantId;

    @Column(name = "store_id", nullable = false, length = 255)
    private String storeId;

    @Column(name = "lot_id", nullable = false, length = 255)
    private String lotId;

    @Column(name = "merchant_product_id", nullable = false, length = 255)
    private String merchantProductId;

    @Column(name = "on_hand_qty", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal onHandQty = BigDecimal.ZERO;

    @Column(name = "reserved_qty", nullable = false, precision = 19, scale = 4)
    @Builder.Default
    private BigDecimal reservedQty = BigDecimal.ZERO;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;
}
