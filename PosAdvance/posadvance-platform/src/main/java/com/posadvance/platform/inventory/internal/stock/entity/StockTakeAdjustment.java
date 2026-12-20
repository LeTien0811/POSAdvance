package com.posadvance.platform.inventory.internal.stock.entity;

import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "stock_take_adjustments", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_adjustment_merchant_store_no", columnNames = { "merchant_id", "store_id", "adjustment_no" })
}, indexes = {
        @Index(name = "idx_adjustment_merchant_store", columnList = "merchant_id, store_id"),
        @Index(name = "idx_adjustment_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTakeAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "adjustment_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "adjustment_no", nullable = false, length = 64)
    private String adjustmentNo;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private StockDocumentStatus status = StockDocumentStatus.DRAFT;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "created_by_membership_id", nullable = false)
    private String createdByMembershipId;

    @Column(name = "approved_by_membership_id")
    private String approvedByMembershipId;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "posted_by_membership_id")
    private String postedByMembershipId;

    @Column(name = "posted_at")
    private LocalDateTime postedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Builder.Default
    @OneToMany(mappedBy = "adjustment", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonManagedReference
    private List<StockTakeAdjustmentItem> items = new ArrayList<>();

    public void addItem(StockTakeAdjustmentItem item) {
        items.add(item);
        item.setAdjustment(this);
    }
}
