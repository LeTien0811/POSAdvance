package com.posadvance.platform.product.api;

public interface MerchantProductWriteApi {

    void assignProduct(String merchantId, String productId);

    void unassignProduct(String merchantId, String productId);
}
