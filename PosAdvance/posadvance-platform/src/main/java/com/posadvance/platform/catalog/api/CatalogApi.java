package com.posadvance.platform.catalog.api;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.product.api.enums.InventoryTrackingMode;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * Consumer-owned catalog projection port used by Inventory and Order.
 *
 * <p>No implementation is supplied by the catalog-contract task: the current
 * Product projection does not populate Category/tracking/source evidence,
 * Store enablement has no verified entity/contract, and tracking mode has no
 * verified Merchant/Store/Product configuration source. An implementation
 * must be provided by the owning Product/Category modules and must fail
 * closed on tenant scope. In particular, the legacy by-id methods must
 * derive the Merchant from the verified WorkingContext/actor and must never
 * return another Merchant's Product merely because its id is known. The
 * Store-enablement method must likewise derive and verify the Store's
 * Merchant; {@code storeId} alone is not authorization.</p>
 */
public interface CatalogApi {

    Optional<ProductSummaryDto> getProductSummary(String merchantId, String productId);

    /** Legacy actor-scoped lookup; see interface tenant-scope requirements. */
    Optional<ProductSummaryDto> getProductSummaryById(String productId);

    /** Legacy actor-scoped batch lookup; see interface tenant-scope requirements. */
    Map<String, ProductSummaryDto> getProductSummariesByIds(Collection<String> productIds);

    Map<String, Boolean> checkProductsEnabledAtStore(
            String storeId, Collection<String> productIds);

    InventoryTrackingMode resolveTrackingMode(
            String merchantId, String storeId, String productId);
}
