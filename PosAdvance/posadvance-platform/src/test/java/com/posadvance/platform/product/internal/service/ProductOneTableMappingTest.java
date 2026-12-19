package com.posadvance.platform.product.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
    void presetIdWithNullVersionIsNewEntityNotDetached() throws Exception {
        // Regression UAT 2026-12-19: System/Customer gan productId
        // truoc attach media, version null. Persistable.isNew() phai
        // true de save() di persist thay vi Hibernate bao detached
        // entity with uninitialized version.
        Product preset = Product.builder().productId("preset-id")
                .name("Ca phe").build();
        assertTrue(preset.isNew());
        assertEquals("preset-id", preset.getId());
        assertNull(preset.getVersion());

        Product atomic = Product.builder().name("Ca phe").build();
        assertTrue(atomic.isNew());
        // assignIdIfMissing/markNotNew la @PrePersist/@PostPersist
        // package-private trong entity; goi qua reflection de test
        // khong ep main mo public chi vi test khac package.
        var assign = Product.class.getDeclaredMethod("assignIdIfMissing");
        assign.setAccessible(true);
        assign.invoke(atomic);
        assertNotNull(atomic.getProductId());
        var mark = Product.class.getDeclaredMethod("markNotNew");
        mark.setAccessible(true);
        mark.invoke(atomic);
        assertFalse(atomic.isNew());
    }

    @Test
    void storeOverrideImpliesStoreRead() {
        assertTrue(EffectivePermissions.satisfies(
                List.of("STORE_PRODUCT_OVERRIDE"), "STORE_PRODUCT_READ"));
    }
}
