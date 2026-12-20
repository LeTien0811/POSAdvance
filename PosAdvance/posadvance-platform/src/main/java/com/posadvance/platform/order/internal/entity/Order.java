package com.posadvance.platform.order.internal.entity;

import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import org.springframework.data.domain.Persistable;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "orders", schema = "order_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order implements Persistable<UUID> {

    /** Immutable creation-path discriminator. Null historical rows require reconciliation. */
    @Column(name="inventory_fulfillment_mode",updatable=false) private String inventoryFulfillmentMode;
    @Column(name="reservation_id",updatable=false) private UUID reservationId;
    @Column(name="inventory_fulfillment_status") private String inventoryFulfillmentStatus;
    @Column(name="inventory_fulfillment_error") private String inventoryFulfillmentError;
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
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
    }

    @PostPersist
    void markNotNew() {
        this.isNewEntity = false;
    }

    @Version
    @Column(name = "version")
    private Long version;

    @Column(name = "store_id", nullable = false)
    private String storeId;

    @Column(name = "merchant_id", nullable = false)
    private String merchantId;

    @Column(name = "customer_id")
    private String customerId;

    /** Trusted creator of this sale; null legacy rows are never assigned to the confirmer. */
    @Column(name = "cashier_keycloak_user_id", updatable = false)
    private String cashierKeycloakUserId;

    @Column(name="currency_code",length=3,updatable=false)
    private String currencyCode;

    @Column(name = "order_code", unique = true)
    private String orderCode;

    @Column(name = "payment_reference")
    private String paymentReference;

    @Column(name = "qr_url", columnDefinition = "TEXT")
    private String qrUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method")
    private PaymentMethod paymentMethod;

    @Column(name = "total_amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private OrderStatus status;

    @Builder.Default
    @Column(name = "return_status", nullable = false)
    private String returnStatus = "NOT_RETURNED";

    @Column(name = "cancelled_by_membership_id")
    private String cancelledByMembershipId;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancellation_reason", columnDefinition = "TEXT")
    private String cancellationReason;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    // --- Tax & Discount Snapshot Fields (Phase O1B / V5_3) ---
    @Column(name = "total_taxable_base", precision = 19, scale = 4)
    private BigDecimal totalTaxableBase;

    @Column(name = "total_vat_amount", precision = 19, scale = 4)
    private BigDecimal totalVatAmount;

    @Column(name = "total_non_taxable_amount", precision = 19, scale = 4)
    private BigDecimal totalNonTaxableAmount;

    @Column(name = "total_outside_scope_amount", precision = 19, scale = 4)
    private BigDecimal totalOutsideScopeAmount;

    @Builder.Default
    @Column(name = "total_order_discount", precision = 19, scale = 4)
    private BigDecimal totalOrderDiscount = BigDecimal.ZERO;

    @Column(name = "price_includes_tax")
    private Boolean priceIncludesTax;

    @Column(name = "taxpayer_profile_version")
    private String taxpayerProfileVersion;

    @Column(name = "tax_policy_version")
    private String taxPolicyVersion;

    @Column(name = "tax_calculation_method")
    private String taxCalculationMethod;

    @Builder.Default
    @Column(name = "tax_calculation_status")
    private String taxCalculationStatus = "UNCLASSIFIED_LEGACY";

    @Column(name = "tax_point_at")
    private java.time.Instant taxPointAt;

    @Column(name = "snapshot_version")
    private String snapshotVersion;

    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(name = "tax_quote_snapshot", columnDefinition = "jsonb")
    private String taxQuoteSnapshot;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Builder.Default
    private List<OrderItem> items = new ArrayList<>();

    @Transient
    private BigDecimal loadedTotalAmount;
    @Transient
    private BigDecimal loadedTotalTaxableBase;
    @Transient
    private BigDecimal loadedTotalVatAmount;
    @Transient
    private BigDecimal loadedTotalNonTaxableAmount;
    @Transient
    private BigDecimal loadedTotalOutsideScopeAmount;
    @Transient
    private BigDecimal loadedTotalOrderDiscount;
    @Transient
    private Boolean loadedPriceIncludesTax;
    @Transient
    private String loadedTaxPolicyVersion;
    @Transient
    private java.time.Instant loadedTaxPointAt;
    @Transient
    private String loadedTaxQuoteSnapshot;
    @Transient
    private OrderStatus loadedStatus;

    @PostLoad
    public void recordLoadedState() {
        this.isNewEntity = false;
        this.loadedTotalAmount = this.totalAmount;
        this.loadedTotalTaxableBase = this.totalTaxableBase;
        this.loadedTotalVatAmount = this.totalVatAmount;
        this.loadedTotalNonTaxableAmount = this.totalNonTaxableAmount;
        this.loadedTotalOutsideScopeAmount = this.totalOutsideScopeAmount;
        this.loadedTotalOrderDiscount = this.totalOrderDiscount;
        this.loadedPriceIncludesTax = this.priceIncludesTax;
        this.loadedTaxPolicyVersion = this.taxPolicyVersion;
        this.loadedTaxPointAt = this.taxPointAt;
        this.loadedTaxQuoteSnapshot = this.taxQuoteSnapshot;
        this.loadedStatus = this.status;
    }

    @PreUpdate
    public void validateFinancialImmutability() {
        if (loadedStatus != null && (loadedStatus == OrderStatus.PENDING_PAYMENT
                || loadedStatus == OrderStatus.AWAITING_PAYMENT
                || loadedStatus.isFinanciallyFinalized()
                || loadedStatus.isTerminal())) {

            if (this.totalAmount != null && loadedTotalAmount != null
                    && this.totalAmount.compareTo(loadedTotalAmount) != 0) {
                throw new IllegalStateException("Illegal mutation: totalAmount is financially frozen for order " + id);
            }
            if (this.totalTaxableBase != null && loadedTotalTaxableBase != null
                    && this.totalTaxableBase.compareTo(loadedTotalTaxableBase) != 0) {
                throw new IllegalStateException(
                        "Illegal mutation: totalTaxableBase is financially frozen for order " + id);
            }
            if (this.totalVatAmount != null && loadedTotalVatAmount != null
                    && this.totalVatAmount.compareTo(loadedTotalVatAmount) != 0) {
                throw new IllegalStateException(
                        "Illegal mutation: totalVatAmount is financially frozen for order " + id);
            }
            if (this.totalNonTaxableAmount != null && loadedTotalNonTaxableAmount != null
                    && this.totalNonTaxableAmount.compareTo(loadedTotalNonTaxableAmount) != 0) {
                throw new IllegalStateException(
                        "Illegal mutation: totalNonTaxableAmount is financially frozen for order " + id);
            }
            if (this.totalOutsideScopeAmount != null && loadedTotalOutsideScopeAmount != null
                    && this.totalOutsideScopeAmount.compareTo(loadedTotalOutsideScopeAmount) != 0) {
                throw new IllegalStateException(
                        "Illegal mutation: totalOutsideScopeAmount is financially frozen for order " + id);
            }
            if (this.totalOrderDiscount != null && loadedTotalOrderDiscount != null
                    && this.totalOrderDiscount.compareTo(loadedTotalOrderDiscount) != 0) {
                throw new IllegalStateException(
                        "Illegal mutation: totalOrderDiscount is financially frozen for order " + id);
            }
            if (!Objects.equals(this.priceIncludesTax, loadedPriceIncludesTax)) {
                throw new IllegalStateException(
                        "Illegal mutation: priceIncludesTax is financially frozen for order " + id);
            }
            if (!Objects.equals(this.taxPolicyVersion, loadedTaxPolicyVersion)) {
                throw new IllegalStateException(
                        "Illegal mutation: taxPolicyVersion is financially frozen for order " + id);
            }
            if (!Objects.equals(this.taxPointAt, loadedTaxPointAt)) {
                throw new IllegalStateException("Illegal mutation: taxPointAt is financially frozen for order " + id);
            }
            if (!Objects.equals(this.taxQuoteSnapshot, loadedTaxQuoteSnapshot)) {
                throw new IllegalStateException(
                        "Illegal mutation: taxQuoteSnapshot is financially frozen for order " + id);
            }
        }
    }

    public void addItem(OrderItem item) {
        if (this.loadedStatus != null && (this.loadedStatus == OrderStatus.PENDING_PAYMENT
                || this.loadedStatus == OrderStatus.AWAITING_PAYMENT
                || this.loadedStatus.isFinanciallyFinalized()
                || this.loadedStatus.isTerminal())) {
            throw new IllegalStateException(
                    "Cannot add items to order in frozen/finalized status " + this.loadedStatus);
        }
        items.add(item);
        item.setOrder(this);
    }
}
