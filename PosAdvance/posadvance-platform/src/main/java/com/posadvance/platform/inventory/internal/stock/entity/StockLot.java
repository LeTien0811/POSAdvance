package com.posadvance.platform.inventory.internal.stock.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "stock_lots", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uq_stock_lots_store_prod_code", columnNames = { "store_id", "merchant_product_id", "lot_code" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockLot {

    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Id
    @Column(name = "lot_id", length = 255)
    private String lotId;

    @Column(name = "merchant_id", nullable = false, length = 255, updatable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false, length = 255, updatable = false)
    private String storeId;

    @Column(name = "merchant_product_id", nullable = false, length = 255, updatable = false)
    private String merchantProductId;

    @Column(name = "lot_code", nullable = false, length = 64, updatable = false)
    private String lotCode;

    @Column(name = "receipt_id", length = 255, updatable = false)
    private String receiptId;

    @Column(name = "receipt_item_id", length = 255, updatable = false)
    private String receiptItemId;

    @Column(name = "supplier_name")
    private String supplierName;

    @Column(name = "received_at", nullable = false, updatable = false)
    @Builder.Default
    private LocalDateTime receivedAt = LocalDateTime.now();

    @Column(name = "manufactured_at", updatable = false)
    private LocalDateTime manufacturedAt;

    @Column(name = "expiry_at", updatable = false)
    private LocalDateTime expiryAt;

    @Column(name = "initial_qty", nullable = false, precision = 15, scale = 4, updatable = false)
    private BigDecimal initialQty;

    @Column(name = "unit_cost", nullable = false, precision = 15, scale = 4, updatable = false)
    private BigDecimal unitCost;

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "ACTIVE"; // ACTIVE, BLOCKED, EXPIRED, QUARANTINE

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
