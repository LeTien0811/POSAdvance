package com.posadvance.platform.product.api;

import java.util.Collection;
import java.util.Map;

/** Explicit Merchant Product tax-activity bindings, not catalogue categories. */
public interface ProductTurnoverActivityApi {
    Map<String,String> findActivities(String merchantId, Collection<String> productIds);
}
