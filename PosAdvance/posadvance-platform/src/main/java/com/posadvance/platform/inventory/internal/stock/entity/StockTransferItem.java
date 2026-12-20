package com.posadvance.platform.inventory.internal.stock.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "stock_transfer_items", schema = "catalog_schema", indexes = {
        @Index(name = "idx_transfer_item_transfer", columnList = "transfer_id"),
        @Index(name = "idx_transfer_item_product", columnList = "merchant_product_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTransferItem {

    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Column(name="target_configuration_id",updatable=false) private java.util.UUID targetConfigurationId;
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "transfer_item_id")
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transfer_id", nullable = false)
    @JsonBackReference
    private StockTransfer transfer;

    @Column(name = "merchant_product_id", nullable = false, updatable = false)
    private String merchantProductId;

    @Column(name = "quantity", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal quantity;

    @Column(name = "notes", length = 255)
    private String notes;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // Snapshot don vi Dot 6 (V5_149, 6A-1b): all-or-none, NULL = dong lich su.
    @Column(name = "unit_code", length = 32, updatable = false) private String unitCode;
    @Column(name = "conversion_rate", precision = 19, scale = 6, updatable = false) private BigDecimal conversionRate;
    @Column(name = "base_unit_code", length = 32, updatable = false) private String baseUnitCode;
    @Column(name = "base_quantity", precision = 19, scale = 4, updatable = false) private BigDecimal baseQuantity;
    @Column(name = "lot_id", length = 255) private String lotId;
    @Column(name = "lot_code", length = 64, updatable = false) private String lotCode;
}
