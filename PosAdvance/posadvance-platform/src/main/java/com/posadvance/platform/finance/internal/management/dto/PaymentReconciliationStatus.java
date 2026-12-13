package com.posadvance.platform.finance.internal.management.dto;

/**
 * Status of Order vs Payment vs Settlement reconciliation.
 */
public enum PaymentReconciliationStatus {
    /**
     * Order total matches Payment amount, Order is PAID, and Payment is SUCCESS.
     */
    MATCHED,

    /**
     * Order is AWAITING_PAYMENT and Payment transaction is PENDING (in-flight payment).
     */
    PENDING,

    /**
     * Payment amount recorded in Finance differs from Order totalAmount.
     */
    AMOUNT_MISMATCH,

    /**
     * Payment is marked SUCCESS but Order is CANCELLED, EXPIRED, or does not exist.
     */
    UNMATCHED_PAYMENT,

    /**
     * Order is marked PAID in Order system but no SUCCESS PaymentTransaction exists in Finance.
     */
    MISSING_PAYMENT_EVIDENCE,

    /**
     * Payment is confirmed in Finance, but bank settlement confirmation is pending.
     */
    SETTLEMENT_PENDING,

    /**
     * Payment is SUCCESS in Finance, but Order is still in AWAITING_PAYMENT (sync pending).
     */
    ORDER_SYNC_PENDING,

    /**
     * Provider (PayOS) has confirmed successful transaction.
     */
    PROVIDER_CONFIRMED,

    /**
     * Bank account statement has reconciled and confirmed receipt of funds.
     */
    SETTLED,

    /**
     * Insufficient evidence (e.g. no automated bank statement feed available).
     */
    INSUFFICIENT_EVIDENCE
}
