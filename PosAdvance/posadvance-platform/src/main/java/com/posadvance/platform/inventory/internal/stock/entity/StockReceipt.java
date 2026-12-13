package com.posadvance.platform.inventory.internal.stock.entity;

import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import com.posadvance.platform.inventory.internal.stock.enums.StockReceiptType;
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
@Table(name = "stock_receipts", schema = "catalog_schema", uniqueConstraints = {
        @UniqueConstraint(name = "uk_receipt_merchant_store_no", columnNames = { "merchant_id", "store_id", "receipt_no" })
}, indexes = {
        @Index(name = "idx_receipt_merchant_store", columnList = "merchant_id, store_id"),
        @Index(name = "idx_receipt_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockReceipt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "receipt_id")
    private String id;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "receipt_no", nullable = false, length = 64)
    private String receiptNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "receipt_type", nullable = false, length = 32)
    private StockReceiptType receiptType;

    @Column(name = "supplier_name", length = 200)
    private String supplierName;

    @Column(name = "supplier_tax_code", length = 32)
    private String supplierTaxCode;

    @Column(name = "supplier_invoice_number", length = 64)
    private String supplierInvoiceNumber;

    @Column(name = "supplier_invoice_date")
    private LocalDate supplierInvoiceDate;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private StockDocumentStatus status = StockDocumentStatus.DRAFT;

    @Builder.Default
    @Column(name = "total_amount", precision = 19, scale = 4)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "created_by_membership_id", nullable = false)
    private String createdByMembershipId;

    @Column(name = "posted_by_membership_id")
    private String postedByMembershipId;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    @Column(name = "posted_at")
    private LocalDateTime postedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Builder.Default
    @OneToMany(mappedBy = "receipt", cascade = CascadeType.ALL, orphanRemoval = true)
    @JsonManagedReference
    private List<StockReceiptItem> items = new ArrayList<>();

    public void addItem(StockReceiptItem item) {
        items.add(item);
        item.setReceipt(this);
    }
}
