package com.posadvance.platform.inventory.internal.stock.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "store_lot_priorities", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uq_store_lot_priority", columnNames = { "store_id", "merchant_product_id", "lot_id" })
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StoreLotPriority {

    @Id
    @Column(name = "priority_id", length = 255)
    private String priorityId;

    @Column(name = "merchant_id", nullable = false, length = 255)
    private String merchantId;

    @Column(name = "store_id", nullable = false, length = 255)
    private String storeId;

    @Column(name = "merchant_product_id", nullable = false, length = 255)
    private String merchantProductId;

    @Column(name = "lot_id", nullable = false, length = 255)
    private String lotId;

    @Column(name = "priority_rank", nullable = false)
    @Builder.Default
    private Integer priorityRank = 1;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "reason")
    private String reason;

    @Column(name = "created_by")
    private String createdBy;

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
