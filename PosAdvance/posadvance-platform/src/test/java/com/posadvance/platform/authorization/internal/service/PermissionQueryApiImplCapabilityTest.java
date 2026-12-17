package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.posadvance.platform.authorization.internal.entity.Permissions;
import org.junit.jupiter.api.Test;

/** Regression: tiền tố mã quyền quyết định capability, không phải substring phụ. */
class PermissionQueryApiImplCapabilityTest {

    private Permissions permission(String code, String resource) {
        return Permissions.builder().code(code).resource(resource).build();
    }

    @Test
    void orderPaymentConfirmIsSalesNotFinance() {
        assertEquals("SALES", PermissionQueryApiImpl.requiredCapability(
                permission("ORDER_PAYMENT_CONFIRM_OWN", "ORDER")));
        assertEquals("SALES", PermissionQueryApiImpl.requiredCapability(
                permission("ORDER_PAYMENT_CONFIRM", "PAYMENT")));
    }

    @Test
    void financeAndAccountingPrefixesKeepCapability() {
        assertEquals("FINANCE", PermissionQueryApiImpl.requiredCapability(
                permission("PAYMENT_OPERATION", "PAYMENT")));
        assertEquals("ACCOUNTING", PermissionQueryApiImpl.requiredCapability(
                permission("ACCOUNTING_POSTING_RETRY", "ACCOUNTING")));
        assertEquals("INVENTORY", PermissionQueryApiImpl.requiredCapability(
                permission("STOCKTAKE_MANAGEMENT", "INVENTORY")));
    }

    @Test
    void unknownPermissionHasNoCapability() {
        assertNull(PermissionQueryApiImpl.requiredCapability(
                permission("PRODUCT_CATALOG", "PRODUCT")));
        assertNull(PermissionQueryApiImpl.requiredCapability(
                permission(null, null)));
    }
}
