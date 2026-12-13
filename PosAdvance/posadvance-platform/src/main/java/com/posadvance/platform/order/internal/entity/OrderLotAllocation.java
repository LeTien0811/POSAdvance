package com.posadvance.platform.order.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "order_lot_allocations", schema = "order_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderLotAllocation {

    @Column(name="configuration_id",updatable=false) private UUID configurationId;
    @Column(name="reservation_id",updatable=false) private UUID reservationId;
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "allocation_id", length = 255)
    private String allocationId;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(name = "order_item_id", nullable = false)
    private UUID orderItemId;

    @Column(name = "merchant_id", nullable = false, length = 255)
    private String merchantId;

    @Column(name = "store_id", nullable = false, length = 255)
    private String storeId;

    @Column(name = "merchant_product_id", nullable = false, length = 255)
    private String merchantProductId;

    @Column(name = "lot_id", nullable = false, length = 255)
    private String lotId;

    @Column(name = "allocated_qty", nullable = false, precision = 15, scale = 4)
    private BigDecimal allocatedQty;

    @Column(name = "unit_cost", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitCost;

    @Column(name = "picking_policy", nullable = false, length = 32)
    @Builder.Default
    private String pickingPolicy = "FEFO"; // FEFO, FIFO, PRIORITY

    @Column(name = "certainty_level", nullable = false, length = 32)
    @Builder.Default
    private String certaintyLevel = "POLICY_ASSUMED"; // POLICY_ASSUMED, SHELF_CONFIRMED, LOT_VERIFIED

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
