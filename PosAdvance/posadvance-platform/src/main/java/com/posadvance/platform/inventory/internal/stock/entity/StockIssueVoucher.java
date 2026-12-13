package com.posadvance.platform.inventory.internal.stock.entity;

import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.enums.StockIssueType;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "stock_issue_vouchers", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_issue_merchant_store_no", columnNames = { "merchant_id", "store_id", "voucher_no" })
}, indexes = {
        @Index(name = "idx_issue_merchant_store", columnList = "merchant_id, store_id"),
        @Index(name = "idx_issue_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockIssueVoucher {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "voucher_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "voucher_no", nullable = false, length = 64)
    private String voucherNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "issue_type", nullable = false, length = 32)
    private StockIssueType issueType;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private StockDocumentStatus status = StockDocumentStatus.DRAFT;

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
    @OneToMany(mappedBy = "voucher", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonManagedReference
    private List<StockIssueItem> items = new ArrayList<>();

    public void addItem(StockIssueItem item) {
        items.add(item);
        item.setVoucher(this);
    }
}
