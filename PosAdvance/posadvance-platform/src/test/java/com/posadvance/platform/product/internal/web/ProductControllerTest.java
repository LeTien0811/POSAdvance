package com.posadvance.platform.product.internal.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.dto.ProductCreateRequest;
import com.posadvance.platform.product.api.dto.ProductUpdateRequest;
import com.posadvance.platform.product.api.enums.VatClassification;
import com.posadvance.platform.product.internal.customer.CustomerProductService;
import com.posadvance.platform.product.internal.customer.CustomerProductService.ProductView;
import com.posadvance.platform.product.internal.service.ProductCapabilityService;

/**
 * Dot 3B Commit 2c: ProductController delegate CustomerProductService,
 * quyen PRODUCT_MANAGE song song legacy, DTO khong nhan merchantId.
 * Muse-side NOT_RUN.
 */
class ProductControllerTest {

    private final CustomerProductService customerProducts =
            mock(CustomerProductService.class);
    private final ProductCapabilityService capabilityService =
            mock(ProductCapabilityService.class);
    private final ProductController controller =
            new ProductController(customerProducts, capabilityService);

    private ProductView view() {
        return new ProductView("p1", "merchant-1", "Ca phe", null, "CF1", null,
                "cat-1", null, "PCS", "PCS", null, "VAT_8", "RATE_8", "GOODS",
                true, null, "ACTIVE", null, 0L, 0, null, null, null, null, null, null, null);
    }

    @Test
    void createDelegatesAndReturns201() {
        when(customerProducts.create(isNull(), isNull(), any())).thenReturn(view());
        var response = controller.create(null, null, new ProductCreateRequest(
                "Ca phe", null, "CF1", null, "PCS", "cat-1", null,
                VatClassification.RATE_8, null, null, null, null, null));
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("p1", response.getBody().getData().productId());
        verify(customerProducts).create(isNull(), isNull(), any());
    }

    @Test
    void capabilitiesDelegatesWorkingContextHeaders() {
        var capability = new ProductCapabilityService.ProductKindCapability(
                "GOODS_ONLY", true,
                java.util.List.of(
                        com.posadvance.platform.product.api.enums.ProductKind.GOODS),
                com.posadvance.platform.product.api.enums.ProductKind.GOODS,
                java.util.List.of("SALES"), null);
        when(capabilityService.resolveForCurrentMerchant())
                .thenReturn(capability);
        var response = controller.capabilities();
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("GOODS_ONLY", response.getBody().getData().mode());
        verify(capabilityService).resolveForCurrentMerchant();
    }

    @Test
    void updateDelegatesWithProductId() {
        when(customerProducts.update(isNull(), isNull(), eq("p1"), any()))
                .thenReturn(view());
        var response = controller.update(null, null, "p1",
                new ProductUpdateRequest("Tra", null, null, null, null, null,
                        null, null, null));
        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(customerProducts).update(isNull(), isNull(), eq("p1"), any());
    }

    @Test
    void mutationsRequireManageOrLegacyAndDtoHasNoMerchantId() {
        for (String method : new String[] {"create", "adopt", "update",
                "changeStatus"}) {
            RequirePermission permission = Arrays.stream(
                    ProductController.class.getDeclaredMethods())
                    .filter(m -> m.getName().equals(method)).findFirst()
                    .orElseThrow().getAnnotation(RequirePermission.class);
            assertTrue(permission.action().contains("PRODUCT_MANAGE"), method);
            assertTrue(permission.action().contains("PRODUCT_MANAGEMENT"), method);
            assertEquals("PRODUCT", permission.resourceType(), method);
        }
        assertTrue(Arrays.stream(ProductCreateRequest.class.getRecordComponents())
                .noneMatch(c -> c.getName().equals("merchantId")
                        || c.getName().equals("storeId")));
        assertTrue(Arrays.stream(ProductUpdateRequest.class.getRecordComponents())
                .noneMatch(c -> c.getName().equals("merchantId")
                        || c.getName().equals("storeId")));
    }
}
