package com.posadvance.platform.catalog.api.price;

/**
 * Authorization port for sharing a Store base price with another Store.
 *
 * <p>No implementation is supplied by the catalog-contract task because no
 * grant entity/service or approved grant lifecycle was found. A provider
 * must verify grant existence, Merchant, source Store/price, target Store,
 * action, expiry/revocation and actor authority, and must fail closed.
 * Existing Price adoption code already fails with provider-unavailable when
 * no unique provider bean exists.</p>
 */
public interface PriceSharingGrantApi {

    boolean permits(
            String grantId,
            String merchantId,
            String sourceStoreId,
            String sourcePriceId,
            String targetStoreId,
            String action);
}
