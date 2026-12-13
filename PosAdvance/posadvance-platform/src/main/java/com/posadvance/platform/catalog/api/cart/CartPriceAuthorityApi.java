package com.posadvance.platform.catalog.api.cart;

/**
 * Cart-owned authority check used by Pricing before freezing/reading a Cart
 * price snapshot. Implementations must verify the verified actor, Cart
 * Merchant/Store/version/status, locked line, Product, quantity and quantity
 * revision; request fields alone are not authorization.
 */
public interface CartPriceAuthorityApi {

    enum Operation {
        FREEZE,
        READ
    }

    void requireAuthorizedLine(CartPriceSnapshotApi.Line request, Operation operation);

    void requireAuthorizedLineRevision(
            CartPriceSnapshotApi.Line request, Operation operation, long revision);
}
