package com.posadvance.platform.inventory.internal.stock.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "stock_daily_close_items", schema = "catalog_schema", indexes = {
        @Index(name = "idx_daily_close_item_close", columnList = "daily_close_id"),
        @Index(name = "idx_daily_close_item_product", columnList = "merchant_product_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockDailyCloseItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "close_item_id")
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "daily_close_id", nullable = false)
    @JsonBackReference
    private StockDailyClose dailyClose;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    @Column(name = "total_sold_qty", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalSoldQty;

    @Column(name = "movement_count", nullable = false)
    private Integer movementCount;

    // Doi soat 6A-7 (V5_157): so co so trong cua so ngay + ton tai thoi
    // diem chot. lot_* NULL = product khong theo lo (khong ap dung).
    @Builder.Default
    @Column(name = "total_returned_qty", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalReturnedQty = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "total_in_qty", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalInQty = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "total_out_qty", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalOutQty = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "net_delta_qty", nullable = false, precision = 19, scale = 4)
    private BigDecimal netDeltaQty = BigDecimal.ZERO;

    @Column(name = "closing_on_hand_qty", precision = 19, scale = 4)
    private BigDecimal closingOnHandQty;

    @Column(name = "lot_on_hand_qty", precision = 19, scale = 4)
    private BigDecimal lotOnHandQty;

    @Column(name = "balance_discrepancy_qty", precision = 19, scale = 4)
    private BigDecimal balanceDiscrepancyQty;

    @Column(name = "lot_discrepancy_qty", precision = 19, scale = 4)
    private BigDecimal lotDiscrepancyQty;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
