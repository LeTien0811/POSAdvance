package com.posadvance.platform.inventory.internal.stock.entity;

import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "stock_daily_closes", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_close_store_business_date", columnNames = { "store_id", "business_date" })
}, indexes = {
        @Index(name = "idx_close_merchant_store", columnList = "merchant_id, store_id"),
        @Index(name = "idx_close_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockDailyClose {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "daily_close_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private StockDocumentStatus status = StockDocumentStatus.DRAFT;

    @Builder.Default
    @Column(name = "total_sale_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalSaleQuantity = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "total_movement_count", nullable = false)
    private Integer totalMovementCount = 0;

    // Dong dau khoang movement da chot (6A-7, V5_157): cua so ngay kinh
    // doanh [window_start_at, window_end_at) tinh lai tai thoi diem POST;
    // tap movement da gom nam o stock_daily_close_movement_refs.
    @Column(name = "movement_window_start_at")
    private LocalDateTime movementWindowStartAt;

    @Column(name = "movement_window_end_at")
    private LocalDateTime movementWindowEndAt;

    @Builder.Default
    @Column(name = "total_in_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalInQuantity = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "total_out_quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalOutQuantity = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "net_quantity_delta", nullable = false, precision = 19, scale = 4)
    private BigDecimal netQuantityDelta = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "discrepancy_product_count", nullable = false)
    private Integer discrepancyProductCount = 0;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "created_by_membership_id", nullable = false)
    private String createdByMembershipId;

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
    @OneToMany(mappedBy = "dailyClose", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonManagedReference
    private List<StockDailyCloseItem> items = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "dailyClose", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonManagedReference
    private List<StockDailyCloseMovementRef> movementRefs = new ArrayList<>();

    public void addItem(StockDailyCloseItem item) {
        items.add(item);
        item.setDailyClose(this);
    }

    public void addMovementRef(StockDailyCloseMovementRef ref) {
        movementRefs.add(ref);
        ref.setDailyClose(this);
    }
}
