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

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
