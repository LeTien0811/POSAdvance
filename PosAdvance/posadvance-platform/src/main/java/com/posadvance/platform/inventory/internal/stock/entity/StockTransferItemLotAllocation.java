package com.posadvance.platform.inventory.internal.stock.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Phan bo so luong co so cua mot dong dieu chuyen theo lo nguon (6A-6b).
 * received + returned khong vuot baseQuantity; phan con lai la dang chuyen.
 */
@Entity
@Table(name = "stock_transfer_item_lot_allocations", schema = "catalog_schema",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_transfer_item_lot_seq",
                        columnNames = {"transfer_item_id", "sequence_no"}),
                @UniqueConstraint(name = "uk_transfer_item_source_lot",
                        columnNames = {"transfer_item_id", "source_lot_id"})
        },
        indexes = @Index(name = "idx_transfer_item_lot_item",
                columnList = "transfer_item_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTransferItemLotAllocation implements Persistable<UUID> {
    @Id
    private UUID id;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @PrePersist
    void prePersist() {
        if (id == null) id = UUID.randomUUID();
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        isNewEntity = false;
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transfer_item_id", nullable = false, updatable = false)
    private StockTransferItem transferItem;

    @Column(name = "sequence_no", nullable = false, updatable = false)
    private Integer sequenceNo;

    @Column(name = "source_lot_id", length = 255, updatable = false)
    private String sourceLotId;

    @Column(name = "source_lot_code", length = 64, updatable = false)
    private String sourceLotCode;

    @Column(name = "destination_lot_id", length = 255)
    private String destinationLotId;

    @Column(name = "destination_lot_code", length = 64)
    private String destinationLotCode;

    @Column(name = "base_quantity", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal baseQuantity;

    @Builder.Default
    @Column(name = "received_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal receivedQuantity = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "returned_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal returnedQuantity = BigDecimal.ZERO;

    @Column(name = "unit_cost", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal unitCost;

    @Column(name = "picking_policy", length = 16, updatable = false)
    private String pickingPolicy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Builder.Default
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Transient
    public BigDecimal remainingQuantity() {
        return baseQuantity.subtract(receivedQuantity).subtract(returnedQuantity);
    }
}
