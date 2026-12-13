package com.posadvance.platform.order.api.dto.calculation;

import com.posadvance.platform.order.internal.enums.OrderStatus;
import com.posadvance.platform.order.internal.enums.PaymentMethod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Committed Order response after successful atomic persistence and state machine transition.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderCheckoutCommitResult {

    private UUID orderId;
    private String orderCode;
    private String merchantId;
    private String storeId;
    private String customerId;
    private OrderStatus status;
    private PaymentMethod paymentMethod;

    // --- Financial Summary ---
    private BigDecimal totalAmount;
    private BigDecimal totalTaxableBase;
    private BigDecimal totalVatAmount;
    private BigDecimal totalNonTaxableAmount;
    private BigDecimal totalOutsideScopeAmount;
    private BigDecimal totalOrderDiscount;
    private Boolean priceIncludesTax;

    // --- Snapshot Metadata ---
    private String taxQuoteId;
    private String taxPolicyVersion;
    private String taxpayerProfileVersion;
    private String taxCalculationStatus;
    private String snapshotVersion;

    // --- Line Items Summary ---
    private List<CheckoutLineItemResult> items;

    // --- Audit / Concurrency ---
    private Long orderVersion;
    private LocalDateTime createdAt;
    private boolean idempotentReplay;
}

