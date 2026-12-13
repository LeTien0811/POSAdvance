package com.posadvance.platform.order.api;

import com.posadvance.platform.order.api.dto.calculation.OrderCheckoutCalculationRequest;
import com.posadvance.platform.order.api.dto.calculation.OrderCheckoutCalculationResult;
import com.posadvance.platform.order.api.dto.calculation.OrderCheckoutCommitRequest;
import com.posadvance.platform.order.api.dto.calculation.OrderCheckoutCommitResult;

/**
 * Public Modular Monolith API for Order Checkout Calculation and Atomic Persistence.
 * Orchestrates:
 * 1. Catalog Product & Store Validation.
 * 2. 5-Tier Price Resolution & Automatic Promotion Application.
 * 3. Deterministic Proportional Order-Level Discount Allocation.
 * 4. Accounting Tax Core Statutory VAT Determination.
 * 5. Atomic Order, OrderItem & Tax Snapshot Persistence under Idempotency Control.
 */
public interface OrderCalculationService {

    /**
     * Computes real-time checkout quote without side effects or database mutations.
     *
     * @param request Validated calculation payload
     * @return Detailed financial calculation breakdown
     */
    OrderCheckoutCalculationResult calculateCheckout(OrderCheckoutCalculationRequest request);

    /**
     * Atomically executes checkout calculation, persists Order and OrderTaxSnapshot,
     * transitions status from DRAFT to PENDING_PAYMENT, and records idempotency key.
     *
     * @param request Commit request containing lines, actor credentials, and idempotency key
     * @return Committed order confirmation
     */
    OrderCheckoutCommitResult commitCheckout(OrderCheckoutCommitRequest request);
}

