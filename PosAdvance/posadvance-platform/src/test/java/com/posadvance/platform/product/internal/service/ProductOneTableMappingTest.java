package com.posadvance.platform.product.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.posadvance.platform.authorization.api.permission.EffectivePermissions;
import com.posadvance.platform.product.internal.entity.Product;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Dot 3B Commit 1: adapter VAT legacy <-> vat_classifications.code,
 * builder tuong thich ghi cot moi, STORE_PRODUCT_OVERRIDE suy ra
 * STORE_PRODUCT_READ. Chua chay phia Muse (NOT_RUN).
 */
class ProductOneTableMappingTest {

    @Test
    void vatLegacyAndCodeRoundTrip() {
        assertEquals("VAT_10", Product.vatCodeFromLegacy("RATE_10"));
        assertEquals("VAT_0", Product.vatCodeFromLegacy(" rate_0 "));
        assertEquals("KCT", Product.vatCodeFromLegacy("KCT"));
        assertEquals("KKKNT", Product.vatCodeFromLegacy("KKKNT"));
        assertEquals("RATE_8", Product.legacyFromVatCode("VAT_8"));
        assertEquals("KCT", Product.legacyFromVatCode("KCT"));
        assertNull(Product.vatCodeFromLegacy(null));
        assertNull(Product.legacyFromVatCode(" "));
    }

    @Test
    void compatBuilderWritesNewColumnsOnly() {
        Product product = Product.builder().name("Ca phe")
                .unitCode("LY").vatClassification("RATE_10").build();
        assertEquals("LY", product.getBaseUomCode());
        assertEquals("VAT_10", product.getVatClassificationCode());
        assertEquals("RATE_10", product.getVatClassification());
        assertEquals(Boolean.FALSE, product.getInitialProduct());
    }

    @Test
    void storeOverrideImpliesStoreRead() {
        assertTrue(EffectivePermissions.satisfies(
                List.of("STORE_PRODUCT_OVERRIDE"), "STORE_PRODUCT_READ"));
    }
}
