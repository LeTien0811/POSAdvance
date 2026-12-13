package com.posadvance.platform.policy.api.enums;

/**
 * Target scope of PolicyAssignment:
 * - MERCHANT: Applies to whole merchant (targetStoreId is null).
 * - STORE: Applies to a specific store (targetStoreId is non-null).
 */
public enum PolicyTargetScope {
    MERCHANT,
    STORE
}
