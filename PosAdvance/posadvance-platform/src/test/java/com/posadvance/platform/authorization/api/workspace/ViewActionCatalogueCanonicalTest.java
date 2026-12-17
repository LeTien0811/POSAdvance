package com.posadvance.platform.authorization.api.workspace;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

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
    void canonicalCreateActionIsNotGrantedByCashConfirmation() {
        var views = ViewActionCatalogue.merchantBusinessPermissionViews();
        assertTrue(views.stream().anyMatch(v -> v.permission().equals("ORDER_CREATE")
                && v.viewId().equals("POS") && v.action().equals("ORDER_CREATE")));
        assertFalse(views.stream().anyMatch(v -> v.action().equals("ORDER_CREATE")
                && !v.permission().equals("ORDER_CREATE")));
    }

    @Test
    void granularConsolidateEmitsUmbrellaAction() {
        assertTrue(ViewActionCatalogue.merchantBusinessPermissionViews().stream()
                .anyMatch(v -> v.permission().equals("PRODUCT_CREATE")
                        && v.action().equals("PRODUCT_MANAGEMENT")));
        assertTrue(ViewActionCatalogue.isMerchantBusinessPermission("ORDER_READ"));
    }
}
