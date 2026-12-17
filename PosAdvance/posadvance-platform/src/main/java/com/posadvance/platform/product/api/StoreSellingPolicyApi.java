package com.posadvance.platform.product.api;
import java.util.UUID;
/** Contract công khai Product module: chính sách bán theo Store cho POS/checkout. */
public interface StoreSellingPolicyApi {
    boolean isSellingEnabled(UUID merchantId, UUID storeId, UUID merchantProductId);
}
