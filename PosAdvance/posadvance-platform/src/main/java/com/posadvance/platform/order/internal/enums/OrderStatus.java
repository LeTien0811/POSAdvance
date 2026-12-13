package com.posadvance.platform.order.internal.enums;

/**
 * Standard Order Status enum for PosAdvance Order V3.1.
 * Strict separation between Order Lifecycle, Finance Payment, and Inventory Fulfillment.
 */
public enum OrderStatus {
    DRAFT("DRAFT"),                         // Order is being configured; mutable items and recalculable tax quote
    PENDING("PENDING"),                     // Legacy synonym for DRAFT / initial state
    PENDING_PAYMENT("PENDING_PAYMENT"),     // Quote locked, Tax Snapshot attached, awaiting payment confirmation
    AWAITING_PAYMENT("AWAITING_PAYMENT"),   // Legacy synonym for PENDING_PAYMENT
    PAID("PAID"),                           // Financial finalization: Payment confirmed by Finance. IMMUTABLE items and snapshot
    FULFILLED("FULFILLED"),                 // Inventory fulfilled/dispatched (separated from payment)
    COMPLETED("COMPLETED"),                 // Terminal success: Order completed
    FAILED("FAILED"),                       // Terminal failure
    EXPIRED("EXPIRED"),                     // Terminal expired: Unpaid after timeout
    CANCELLED("CANCELLED");                 // Terminal cancelled: Cancelled prior to financial completion

    private final String value;

    OrderStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    /**
     * Returns true if this state represents terminal state from which no further transitions are allowed.
     */
    public boolean isTerminal() {
        return this == COMPLETED || this == CANCELLED || this == EXPIRED || this == FAILED;
    }

    /**
     * Returns true if financial finalization has occurred.
     * When finalized, items, totals, and Tax Snapshot are 100% IMMUTABLE.
     */
    public boolean isFinanciallyFinalized() {
        return this == PAID || this == FULFILLED || this == COMPLETED || this == CANCELLED;
    }

    /**
     * Checks if transitioning from this status to target status is valid in Order Lifecycle.
     */
    public boolean canTransitionTo(OrderStatus next) {
        if (next == null || isTerminal()) {
            return false;
        }

        switch (this) {
            case DRAFT:
            case PENDING:
                return next == PENDING_PAYMENT || next == AWAITING_PAYMENT || next == CANCELLED;

            case PENDING_PAYMENT:
            case AWAITING_PAYMENT:
                return next == PAID || next == CANCELLED || next == EXPIRED;

            case PAID:
                // Direct jump to COMPLETED is allowed for instant POS retail over-the-counter handover
                return next == FULFILLED || next == COMPLETED;

            case FULFILLED:
                return next == COMPLETED;

            default:
                return false;
        }
    }
}
