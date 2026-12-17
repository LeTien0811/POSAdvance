package com.posadvance.platform.authorization.api.workspace;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** ALIAS/CONSOLIDATE: mã canonical đã seed phải sinh action legacy tương đương. */
class ViewActionCatalogueCanonicalTest {

    @Test
    void canonicalAliasEmitsLegacyAction() {
        assertTrue(ViewActionCatalogue.merchantBusinessPermissionViews().stream()
                .anyMatch(v -> v.permission().equals("PRODUCT_READ")
                        && v.viewId().equals("PRODUCTS")
                        && v.action().equals("PRODUCT_CATALOG")));
    }

    @Test
    void granularConsolidateEmitsUmbrellaAction() {
        assertTrue(ViewActionCatalogue.merchantBusinessPermissionViews().stream()
                .anyMatch(v -> v.permission().equals("PRODUCT_CREATE")
                        && v.action().equals("PRODUCT_MANAGEMENT")));
        assertTrue(ViewActionCatalogue.isMerchantBusinessPermission("ORDER_READ"));
    }
}
