package com.posadvance.platform.inventory.internal.stock.entity;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "stock_receipt_items", schema = "catalog_schema", indexes = {
        @Index(name = "idx_receipt_item_receipt", columnList = "receipt_id"),
        @Index(name = "idx_receipt_item_product", columnList = "merchant_product_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockReceiptItem {

    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "receipt_item_id")
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receipt_id", nullable = false)
    @JsonBackReference
    private StockReceipt receipt;

    @Column(name = "merchant_product_id", nullable = false, updatable = false)
    private String merchantProductId;

    @Column(name = "quantity_received", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal quantityReceived;

    @Builder.Default
    @Column(name = "unit_cost", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal unitCost = BigDecimal.ZERO;

    @Builder.Default
    @Column(name = "line_total", nullable = false, precision = 19, scale = 4, updatable = false)
    private BigDecimal lineTotal = BigDecimal.ZERO;

    @Column(name = "notes", length = 255)
    private String notes;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // Snapshot don vi Dot 6 (V5_149, 6A-1b): all-or-none, NULL = dong lich su.
    @Column(name = "unit_code", length = 32, updatable = false) private String unitCode;
    @Column(name = "conversion_rate", precision = 19, scale = 6, updatable = false) private BigDecimal conversionRate;
    @Column(name = "base_unit_code", length = 32, updatable = false) private String baseUnitCode;
    @Column(name = "base_quantity", precision = 19, scale = 4, updatable = false) private BigDecimal baseQuantity;
    // lot_id ghi tai post (lo duoc tao/doi chieu khi ghi so) nen khong updatable=false.
    @Column(name = "lot_id", length = 255) private String lotId;
    // Thong tin lo khai tren phieu (V5_154, 6A-6a): bat buoc voi hang theo lo.
    @Column(name = "lot_code", length = 64, updatable = false) private String lotCode;
    @Column(name = "manufactured_at", updatable = false) private LocalDateTime manufacturedAt;
    @Column(name = "expiry_at", updatable = false) private LocalDateTime expiryAt;
}
