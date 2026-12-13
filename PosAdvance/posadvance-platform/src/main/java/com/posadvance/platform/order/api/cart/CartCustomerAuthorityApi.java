package com.posadvance.platform.order.api.cart;
/** Implemented by the actual Customer owner. Missing/ambiguous provider denies a non-null customer attachment. */
public interface CartCustomerAuthorityApi {
    void requireCustomer(String merchantId,String storeId,String customerId);
}
