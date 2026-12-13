package com.posadvance.platform.accounting.api.tax;

/**
 * Status of the tax calculation execution under PosAdvance Accounting Tax Core.
 */
public enum TaxCalculationStatus {
    /**
     * Successfully calculated against active, legally approved tax rules.
     */
    CALCULATED,

    /**
     * Successfully computed with full tax quote snapshot.
     */
    COMPUTED,

    /**
     * Legacy order with missing, unclassified, or unverified historical tax metadata.
     * Preserves historical total amount; does not infer fictitious VAT rates or bases.
     */
    UNCLASSIFIED_LEGACY,

    /**
     * Fallback calculation applied under an explicitly approved emergency fallback policy.
     * STRICT AUDIT NOTICE: Prohibited from applying fictitious legal tax rates automatically.
     */
    FALLBACK_APPLIED,

    /**
     * Taxpayer profile missing for the given merchant.
     */
    PROFILE_MISSING,

    /**
     * Tax rule not found for product tax classification and effective timestamp.
     */
    RULE_NOT_FOUND,

    /**
     * Tax rule exists but has not achieved APPROVED / IMPLEMENTED status.
     */
    RULE_NOT_APPROVED,

    /**
     * Requested tax policy version is outside effective temporal bounds.
     */
    POLICY_NOT_EFFECTIVE,

    /**
     * Multiple conflicting or overlapping rules found for the same product and timestamp.
     */
    RULE_AMBIGUOUS,

    /**
     * Tax calculation method requested (e.g. Direct Method) is unsupported in current engine.
     */
    METHOD_UNSUPPORTED
}
