package com.posadvance.platform.catalog.api.enums;

/**
 * Shared price-resolution source carried by quote/effective-price contracts.
 * SYSTEM_BASE is retained because existing contracts and frozen-quote
 * validation distinguish it; whether it may be selected as a selling-price
 * fallback remains an Owner decision and is not decided by this enum.
 */
public enum PriceSource {
    STORE_SCHEDULED,
    STORE_BASE,
    MERCHANT_SCHEDULED,
    MERCHANT_BASE,
    SYSTEM_BASE
}
