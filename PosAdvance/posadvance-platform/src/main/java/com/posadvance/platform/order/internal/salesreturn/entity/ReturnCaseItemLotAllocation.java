package com.posadvance.platform.order.internal.salesreturn.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Phan bo so luong co so tra ve tung lo goc (6A-5a, V5_152). */
@Entity
@Table(name = "return_case_item_lot_allocations", schema = "order_schema",
        uniqueConstraints = @UniqueConstraint(name = "uk_return_item_lot",
                columnNames = {"return_case_item_id", "lot_id"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnCaseItemLotAllocation implements Persistable<UUID> {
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
    @JoinColumn(name = "return_case_item_id", nullable = false, updatable = false)
    private ReturnCaseItem returnCaseItem;

    @Column(name = "lot_id", nullable = false, length = 255, updatable = false)
    private String lotId;

    @Column(name = "base_quantity", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal baseQuantity;

    @Column(name = "unit_cost", precision = 19, scale = 4, updatable = false)
    private BigDecimal unitCost;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
}
