package com.posadvance.platform.order.internal.enums;

/**
 * Item type classification for PosAdvance Order V3.1.
 * Defines clear product identity conventions and boundaries.
 */
public enum OrderItemType {
    /**
     * Standard product selected from Merchant Catalog.
     * Strictly requires a valid, non-blank merchantProductId.
     */
    CATALOG,

    /**
     * Historical legacy item originating from schema V2.0.
     * Retains original variantId; merchantProductId may be resolved or UNRESOLVED.
     */
    LEGACY,

    /**
     * Ad-hoc manual item. Reserved for future PO-approved workflow with separate
     * permissions and tax classification. Currently disabled/unsupported.
     */
    MANUAL
}

