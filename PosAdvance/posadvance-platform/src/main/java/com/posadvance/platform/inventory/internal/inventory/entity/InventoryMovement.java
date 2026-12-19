package com.posadvance.platform.inventory.internal.inventory.entity;

import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "inventory_movements", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_movement_idempotency_key", columnNames = { "idempotency_key" })
}, indexes = {
        @Index(name = "idx_movement_merchant_store_date", columnList = "merchant_id, store_id, occurred_at"),
        @Index(name = "idx_movement_product", columnList = "merchant_product_id"),
        @Index(name = "idx_movement_source", columnList = "source_type, source_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryMovement {

    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Column(name="reservation_id",updatable=false) private java.util.UUID reservationId;
    @Column(name="line_cogs",precision=19,scale=4,updatable=false) private BigDecimal lineCogs;
    @Column(name="costing_method",updatable=false) private String costingMethod;
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "movement_id")
    private String id;

    @Column(name = "merchant_id", nullable = false, updatable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false, updatable = false)
    private String storeId;

    @Column(name = "merchant_product_id", nullable = false, updatable = false)
    private String merchantProductId;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 32, updatable = false)
    private MovementType movementType;

    @Column(name = "quantity_delta", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal quantityDelta;

    @Column(name = "source_type", nullable = false, length = 32, updatable = false)
    private String sourceType;

    @Column(name = "source_id", nullable = false, updatable = false)
    private String sourceId;

    @Column(name = "source_line_id", updatable = false)
    private String sourceLineId;

    @Builder.Default
    @Column(name = "unit_cost", precision = 19, scale = 4, updatable = false)
    private BigDecimal unitCost = BigDecimal.ZERO;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private LocalDateTime occurredAt;

    @CreationTimestamp
    @Column(name = "recorded_at", nullable = false, updatable = false)
    private LocalDateTime recordedAt;

    @Column(name = "created_by_membership_id", updatable = false)
    private String createdByMembershipId;

    @Column(name = "idempotency_key", nullable = false, length = 128, updatable = false)
    private String idempotencyKey;

    @Column(name = "reversal_of_movement_id", updatable = false)
    private String reversalOfMovementId;

    // Snapshot don vi + lo Dot 6 (V5_149, 6A-1b): quantity_delta la delta co so co dau,
    // transaction_quantity cung dau; lot_id NULL = khong theo lo/SERVICE.
    @Column(name = "unit_code", length = 32, updatable = false) private String unitCode;
    @Column(name = "transaction_quantity", precision = 19, scale = 4, updatable = false) private BigDecimal transactionQuantity;
    @Column(name = "conversion_rate", precision = 19, scale = 6, updatable = false) private BigDecimal conversionRate;
    @Column(name = "base_unit_code", length = 32, updatable = false) private String baseUnitCode;
    @Column(name = "lot_id", length = 255, updatable = false) private String lotId;
}
