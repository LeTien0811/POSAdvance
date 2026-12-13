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
}
