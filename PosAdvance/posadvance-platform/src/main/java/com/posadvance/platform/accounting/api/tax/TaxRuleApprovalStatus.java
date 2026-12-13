package com.posadvance.platform.accounting.api.tax;

/**
 * Strict legal audit approval workflow for Tax Rules.
 * Rules cannot be applied in production unless status is APPROVED or IMPLEMENTED.
 */
public enum TaxRuleApprovalStatus {
    /**
     * Rule text automatically extracted from legal corpus by AI or data mining.
     */
    EXTRACTED,

    /**
     * Rule requires human legal/accounting review.
     */
    NEEDS_REVIEW,

    /**
     * Rule verified by accounting domain reviewer against statutory texts.
     */
    VERIFIED_BY_REVIEWER,

    /**
     * Officially approved by authorized Chief Accountant / Tax Legal Officer.
     * Eligible for production tax calculation.
     */
    APPROVED,

    /**
     * Officially active and implemented in system configuration.
     */
    IMPLEMENTED
}

