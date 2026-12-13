package com.posadvance.platform.inventory.internal.stock.entity;

import com.posadvance.platform.inventory.internal.stock.enums.StockTransferStatus;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "stock_transfers", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_transfer_merchant_no", columnNames = { "merchant_id", "transfer_no" })
}, indexes = {
        @Index(name = "idx_transfer_merchant_from_store", columnList = "merchant_id, from_store_id"),
        @Index(name = "idx_transfer_merchant_to_store", columnList = "merchant_id, to_store_id"),
        @Index(name = "idx_transfer_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTransfer {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "transfer_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "from_store_id", nullable = false)
    private String fromStoreId;

    @Column(name = "to_store_id", nullable = false)
    private String toStoreId;

    @Column(name = "transfer_no", nullable = false, length = 64)
    private String transferNo;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private StockTransferStatus status = StockTransferStatus.DRAFT;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "created_by_membership_id", nullable = false)
    private String createdByMembershipId;

    @Column(name = "dispatched_by_membership_id")
    private String dispatchedByMembershipId;

    @Column(name = "received_by_membership_id")
    private String receivedByMembershipId;

    @Column(name = "dispatched_at")
    private LocalDateTime dispatchedAt;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Builder.Default
    @OneToMany(mappedBy = "transfer", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonManagedReference
    private List<StockTransferItem> items = new ArrayList<>();

    public void addItem(StockTransferItem item) {
        items.add(item);
        item.setTransfer(this);
    }
}
