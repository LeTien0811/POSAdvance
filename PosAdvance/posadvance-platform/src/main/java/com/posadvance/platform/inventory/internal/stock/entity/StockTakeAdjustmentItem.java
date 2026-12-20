package com.posadvance.platform.inventory.internal.stock.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "stock_take_adjustment_items", schema = "catalog_schema", indexes = {
        @Index(name = "idx_adjustment_item_adjustment", columnList = "adjustment_id"),
        @Index(name = "idx_adjustment_item_product", columnList = "merchant_product_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTakeAdjustmentItem {

    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "item_id")
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "adjustment_id", nullable = false)
    @JsonBackReference
    private StockTakeAdjustment adjustment;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    @Column(name = "system_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal systemQuantity;

    @Column(name = "actual_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal actualQuantity;

    @Column(name = "difference_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal differenceQuantity;

    @Column(name = "reason", length = 255)
    private String reason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // Snapshot don vi + lo Dot 6 (V5_149, 6A-1b): ba cot quantity hien huu la so co so.
    @Column(name = "unit_code", length = 32) private String unitCode;
    @Column(name = "conversion_rate", precision = 19, scale = 6) private BigDecimal conversionRate;
    @Column(name = "base_unit_code", length = 32) private String baseUnitCode;
    @Column(name = "lot_id", length = 255) private String lotId;
    @Column(name = "lot_code", length = 64) private String lotCode;
}
