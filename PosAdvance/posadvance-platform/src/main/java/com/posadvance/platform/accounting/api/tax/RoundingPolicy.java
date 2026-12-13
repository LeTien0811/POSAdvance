package com.posadvance.platform.accounting.api.tax;

/**
 * Rounding and remainder reconciliation policy for tax calculations.
 */
public enum RoundingPolicy {
    /**
     * Compute and round tax independently on each line item.
     */
    PER_LINE,

    /**
     * Group items by tax rate/category, calculate group tax, and deterministically
     * reconcile rounding remainder to the highest value item in that group.
     */
    PER_TAX_GROUP,

    /**
     * Calculate tax on total document bases.
     */
    WHOLE_DOCUMENT
}

