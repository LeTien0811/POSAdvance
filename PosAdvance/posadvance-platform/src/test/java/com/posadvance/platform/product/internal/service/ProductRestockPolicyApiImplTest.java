package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.catalog.api.dto.ProductSummaryDto;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProductRestockPolicyApiImplTest {

    @Test
    void activeTrackedGoodsInMerchantCanRestock() {
        MerchantProductQueryApi products = mock(MerchantProductQueryApi.class);
        when(products.getProductSummary("merchant-1", "product-1"))
                .thenReturn(Optional.of(summary("ACTIVE", true, "GOODS")));

        var decision = new ProductRestockPolicyApiImpl(products)
                .evaluate("merchant-1", "store-1", "product-1");

        assertTrue(decision.allowed());
        assertEquals("merchant-1", decision.merchantId());
        assertEquals("store-1", decision.storeId());
        assertEquals("product-1", decision.merchantProductId());
        assertEquals(ProductRestockPolicyApiImpl.POLICY_VERSION, decision.policyVersion());
    }

    @Test
    void inactiveUntrackedServiceAndForeignProductCannotRestock() {
        assertFalse(evaluate(Optional.of(summary("INACTIVE", true, "GOODS"))));
        assertFalse(evaluate(Optional.of(summary("ACTIVE", false, "GOODS"))));
        assertFalse(evaluate(Optional.of(summary("ACTIVE", true, "SERVICE"))));
        assertFalse(evaluate(Optional.empty()));
    }

    private boolean evaluate(Optional<ProductSummaryDto> product) {
        MerchantProductQueryApi products = mock(MerchantProductQueryApi.class);
        when(products.getProductSummary("merchant-1", "product-1")).thenReturn(product);
        return new ProductRestockPolicyApiImpl(products)
                .evaluate("merchant-1", "store-1", "product-1").allowed();
    }

    private ProductSummaryDto summary(String status, boolean trackInventory, String productKind) {
        return new ProductSummaryDto("product-1", "merchant-1", null, "category-1",
                "Coca", "SKU-1", "LON", trackInventory, status, null,
                productKind, "VAT10");
    }
}
