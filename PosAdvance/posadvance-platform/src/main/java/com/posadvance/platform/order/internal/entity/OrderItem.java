package com.posadvance.platform.order.internal.entity;

import com.posadvance.platform.order.internal.enums.OrderItemType;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "order_items", schema = "order_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderItem implements Persistable<UUID> {

    @Column(name="configuration_id",updatable=false) private java.util.UUID configurationId;
    @Column(name="product_kind",length=16,updatable=false) private String productKind;
    @Column(name="inventory_tracking_mode",updatable=false) private String inventoryTrackingMode;
    @Column(name="cost_evidence_status") private String costEvidenceStatus;
    @Column(name="line_cogs",precision=19,scale=4) private java.math.BigDecimal lineCogs;
    // Snapshot giá tại checkout (DEC-V2-08): giá gốc trước giảm, tổng giảm dòng,
    // bằng chứng khuyến mãi JSON từ quote server; bất biến sau khi tạo đơn.
    @Column(name="base_unit_price",precision=19,scale=4,updatable=false) private java.math.BigDecimal baseUnitPrice;
    @Column(name="line_discount_total",precision=19,scale=4,updatable=false) private java.math.BigDecimal lineDiscountTotal;
    @Column(name="promotion_snapshot",columnDefinition="TEXT",updatable=false) private String promotionSnapshot;
    // Snapshot khuyến mãi Đợt 5 Commit 1 (V5_147, Mục 10.4): đơn vị áp
    // dụng, giảm danh nghĩa/thực áp, cờ chạm trần pháp lý 50% và cờ
    // chương trình tập trung. Nullable: đơn cũ giữ NULL, không suy diễn.
    @Column(name="promotion_unit_code",length=32,updatable=false) private String promotionUnitCode;
    @Column(name="promotion_nominal_discount",precision=19,scale=4,updatable=false) private java.math.BigDecimal promotionNominalDiscount;
    @Column(name="promotion_applied_discount",precision=19,scale=4,updatable=false) private java.math.BigDecimal promotionAppliedDiscount;
    @Column(name="promotion_capped_by_legal_limit",updatable=false) private Boolean promotionCappedByLegalLimit;
    @Column(name="promotion_concentrated_program",updatable=false) private Boolean promotionConcentratedProgram;
    @Id
    private UUID id;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @PostPersist
    void markNotNew() {
        this.isNewEntity = false;
    }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    /**
     * Item type classification: CATALOG, LEGACY, or MANUAL.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "item_type", nullable = false)
    @Builder.Default
    private OrderItemType itemType = OrderItemType.CATALOG;

    /**
     * Legacy variant ID from legacy microservice catalog (preserved for historical traceability).
     */
    @Column(name = "variant_id")
    private String variantId;

    /**
     * Standardized merchant product ID in PosAdvance Modular Monolith catalog.
     * Nullable for unresolved historical legacy rows; validated as mandatory for CATALOG checkouts.
     */
    @Column(name = "merchant_product_id")
    private String merchantProductId;

    /**
     * Status of identity resolution: 'VERIFIED_CATALOG_MAPPING' or 'UNRESOLVED'.
     */
    @Builder.Default
    @Column(name = "identity_resolution_status")
    private String identityResolutionStatus = "UNRESOLVED";

    @Column(name = "mapping_evidence")
    private String mappingEvidence;

    @Column(name = "sku")
    private String sku;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(name = "base_unit", nullable = false)
    private String baseUnit;

    /** Snapshot đơn vị bán, số lượng bán, tỷ lệ quy đổi và số lượng cơ sở bất biến tại thời điểm tạo đơn (CP-02). */
    @Column(name = "selling_unit", length = 32, updatable = false)
    private String sellingUnit;

    @Column(name = "selling_quantity", precision = 19, scale = 4, updatable = false)
    private BigDecimal sellingQuantity;

    @Column(name = "conversion_factor", precision = 19, scale = 6, updatable = false)
    private BigDecimal conversionFactor;

    @Column(name = "base_quantity", precision = 19, scale = 4, updatable = false)
    private BigDecimal baseQuantity;

    @Column(name = "unit_conversion_id", updatable = false)
    private UUID unitConversionId;

    @Column(name = "unit_conversion_version", updatable = false)
    private Long unitConversionVersion;

    @Column(name = "quantity", nullable = false, precision = 19, scale = 4)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 4)
    private BigDecimal unitPrice;

    /** Historical cost PER UNIT; TRACKED uses the SALE valuation, UNTRACKED is zero/unvalued.
     * Line COGS = quantity * baseCogs. Never the selling price or a live catalog lookup. */
    @Column(name = "base_cogs", precision = 19, scale = 4)
    private BigDecimal baseCogs;

    @Column(name = "line_total", nullable = false, precision = 19, scale = 4)
    private BigDecimal lineTotal;

    @Column(name = "batch_deduction_metadata", columnDefinition = "TEXT")
    private String batchDeductionMetadata;

    // --- VAT & Tax Snapshot Fields ---
    @Column(name = "price_includes_tax")
    private Boolean priceIncludesTax;

    @Column(name = "tax_category")
    private String taxCategory;

    @Column(name = "tax_rate_code")
    private String taxRateCode;

    @Column(name = "vat_rate", precision = 6, scale = 4)
    private BigDecimal vatRate;

    @Column(name = "taxable_base", precision = 19, scale = 4)
    private BigDecimal taxableBase;

    @Column(name = "vat_amount", precision = 19, scale = 4)
    private BigDecimal vatAmount;

    @Column(name="direct_turnover_base",precision=19,scale=4,updatable=false)
    private BigDecimal directTurnoverBase;
    @Column(name="direct_turnover_vat_amount",precision=19,scale=4,updatable=false)
    private BigDecimal directTurnoverVatAmount;
    @Column(name="direct_turnover_evidence",columnDefinition="text",updatable=false)
    private String directTurnoverEvidence;

    @Column(name = "non_taxable_amount", precision = 19, scale = 4)
    private BigDecimal nonTaxableAmount;

    @Column(name = "outside_scope_amount", precision = 19, scale = 4)
    private BigDecimal outsideScopeAmount;

    @Builder.Default
    @Column(name = "allocated_order_discount", precision = 19, scale = 4)
    private BigDecimal allocatedOrderDiscount = BigDecimal.ZERO;

    @Column(name = "tax_rule_id")
    private String taxRuleId;

    @Column(name = "tax_rule_version")
    private String taxRuleVersion;

    @Column(name = "legal_reference")
    private String legalReference;

    @Column(name = "rounding_evidence")
    private String roundingEvidence;

    @Transient
    private BigDecimal loadedQuantity;
    @Transient
    private BigDecimal loadedUnitPrice;
    @Transient
    private BigDecimal loadedLineTotal;
    @Transient
    private BigDecimal loadedAllocatedOrderDiscount;
    @Transient
    private BigDecimal loadedVatRate;
    @Transient
    private BigDecimal loadedVatAmount;
    @Transient
    private BigDecimal loadedTaxableBase;

    @Transient private BigDecimal loadedBaseCogs;
    @Transient private BigDecimal loadedLineCogs;
    @PostLoad
    public void recordLoadedState() {
        this.isNewEntity = false;
        this.loadedBaseCogs=this.baseCogs;this.loadedLineCogs=this.lineCogs;
        this.loadedQuantity = this.quantity;
        this.loadedUnitPrice = this.unitPrice;
        this.loadedLineTotal = this.lineTotal;
        this.loadedAllocatedOrderDiscount = this.allocatedOrderDiscount;
        this.loadedVatRate = this.vatRate;
        this.loadedVatAmount = this.vatAmount;
        this.loadedTaxableBase = this.taxableBase;
    }

    /**
     * Enforces domain identity constraints on item creation / mutation.
     */
    @PrePersist
    public void validateProductIdentityOnPersist() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        validateProductIdentity();
    }

    @PreUpdate
    public void validateProductIdentityAndFinancialFreeze() {
        validateProductIdentity();
        validateItemFinancialImmutability();
    }

    private void validateProductIdentity() {
        if (itemType == OrderItemType.CATALOG) {
            if (merchantProductId == null || merchantProductId.trim().isEmpty()) {
                throw new IllegalArgumentException("merchantProductId is required for CATALOG order items");
            }
            if (identityResolutionStatus == null || "UNRESOLVED".equals(identityResolutionStatus)) {
                this.identityResolutionStatus = "VERIFIED_CATALOG_MAPPING";
            }
        } else if (itemType == OrderItemType.MANUAL) {
            throw new UnsupportedOperationException("MANUAL item type is currently disabled pending PO approval and tax classification policy.");
        }
        // LEGACY items: merchantProductId may be null, variantId is preserved.
    }

    private void validateItemFinancialImmutability() {
        if(loadedBaseCogs!=null && (baseCogs==null || loadedBaseCogs.compareTo(baseCogs)!=0))throw new IllegalStateException("ORIGINAL_ORDER_COST_IMMUTABLE");
        if(loadedLineCogs!=null && (lineCogs==null || loadedLineCogs.compareTo(lineCogs)!=0))throw new IllegalStateException("ORIGINAL_ORDER_COGS_IMMUTABLE");
        if (order != null && order.getStatus() != null) {
            var st = order.getStatus();
            if (st == com.posadvance.platform.order.internal.enums.OrderStatus.PENDING_PAYMENT
                    || st == com.posadvance.platform.order.internal.enums.OrderStatus.AWAITING_PAYMENT
                    || st.isFinanciallyFinalized()
                    || st.isTerminal()) {

                if (this.quantity != null && loadedQuantity != null && this.quantity.compareTo(loadedQuantity) != 0) {
                    throw new IllegalStateException("Illegal mutation: OrderItem quantity is financially frozen for item " + id);
                }
                if (this.unitPrice != null && loadedUnitPrice != null && this.unitPrice.compareTo(loadedUnitPrice) != 0) {
                    throw new IllegalStateException("Illegal mutation: OrderItem unitPrice is financially frozen for item " + id);
                }
                if (this.lineTotal != null && loadedLineTotal != null && this.lineTotal.compareTo(loadedLineTotal) != 0) {
                    throw new IllegalStateException("Illegal mutation: OrderItem lineTotal is financially frozen for item " + id);
                }
                if (this.allocatedOrderDiscount != null && loadedAllocatedOrderDiscount != null
                        && this.allocatedOrderDiscount.compareTo(loadedAllocatedOrderDiscount) != 0) {
                    throw new IllegalStateException("Illegal mutation: OrderItem discount is financially frozen for item " + id);
                }
                if (this.vatRate != null && loadedVatRate != null && this.vatRate.compareTo(loadedVatRate) != 0) {
                    throw new IllegalStateException("Illegal mutation: OrderItem vatRate is financially frozen for item " + id);
                }
                if (this.vatAmount != null && loadedVatAmount != null && this.vatAmount.compareTo(loadedVatAmount) != 0) {
                    throw new IllegalStateException("Illegal mutation: OrderItem vatAmount is financially frozen for item " + id);
                }
                if (this.taxableBase != null && loadedTaxableBase != null && this.taxableBase.compareTo(loadedTaxableBase) != 0) {
                    throw new IllegalStateException("Illegal mutation: OrderItem taxableBase is financially frozen for item " + id);
                }
            }
        }
    }

    // Snapshot phan loai VAT dong Dot 6 (V5_149, 6A-1b): lop phan loai Product,
    // vat_rate hien huu la rateFraction cua Tax Core. NULL = don cu.
    @Column(name = "vat_classification_code", length = 32, updatable = false) private String vatClassificationCode;
    @Column(name = "vat_tax_treatment", length = 16, updatable = false) private String vatTaxTreatment;
    @Column(name = "vat_rate_percent", precision = 5, scale = 2, updatable = false) private BigDecimal vatRatePercent;
    @Column(name = "vat_einvoice_tax_code", length = 32, updatable = false) private String vatEinvoiceTaxCode;
}
