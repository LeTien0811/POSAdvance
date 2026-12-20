package com.posadvance.platform.inventory.internal.stock.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "stock_issue_items", schema = "catalog_schema", indexes = {
        @Index(name = "idx_issue_item_voucher", columnList = "voucher_id"),
        @Index(name = "idx_issue_item_product", columnList = "merchant_product_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockIssueItem {

    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "voucher_item_id")
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "voucher_id", nullable = false)
    @JsonBackReference
    private StockIssueVoucher voucher;

    @Column(name = "merchant_product_id", nullable = false)
    private String merchantProductId;

    @Column(name = "quantity_issued", nullable = false, precision = 19, scale = 4)
    private BigDecimal quantityIssued;

    @Column(name = "reason", length = 255)
    private String reason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // Snapshot don vi Dot 6 (V5_149, 6A-1b): all-or-none, NULL = dong lich su.
    @Column(name = "unit_code", length = 32) private String unitCode;
    @Column(name = "conversion_rate", precision = 19, scale = 6) private BigDecimal conversionRate;
    @Column(name = "base_unit_code", length = 32) private String baseUnitCode;
    @Column(name = "base_quantity", precision = 19, scale = 4) private BigDecimal baseQuantity;
    @Column(name = "lot_id", length = 255) private String lotId;
    @Column(name = "lot_code", length = 64) private String lotCode;
}
