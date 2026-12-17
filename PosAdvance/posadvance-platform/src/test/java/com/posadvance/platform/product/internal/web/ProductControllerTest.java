package com.posadvance.platform.product.internal.web;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.ProductWriteApi;
import com.posadvance.platform.product.api.dto.ProductCreateRequest;
import com.posadvance.platform.product.api.dto.ProductSummaryResponse;
import com.posadvance.platform.product.api.dto.ProductUpdateRequest;
import com.posadvance.platform.product.api.dto.UpdateProductRequest;
import com.posadvance.platform.product.api.enums.VatClassification;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Contract HTTP mutation Product: delegate đúng API hiện hữu, quyền
 * PRODUCT_CREATE hoặc PRODUCT_MANAGEMENT cho create; chỉ PRODUCT_MANAGEMENT
 * cho update/deactivate. DTO không nhận merchantId/storeId từ client.
 */
class ProductControllerTest {

        private final AtomicProductCreateApi atomic = mock(AtomicProductCreateApi.class);
        private final ProductWriteApi write = mock(ProductWriteApi.class);
        private final ProductController controller = new ProductController(atomic, write);

        @Test
        void createDelegatesToAtomicApiAndReturns201() {
                when(atomic.create(any())).thenReturn(new AtomicProductCreateApi.Result("p1", "c1", "ACTIVE"));

                var response = controller.create(new ProductCreateRequest(
                                "Cà phê", null, "CF1", null, "PCS", "c1", null,
                                VatClassification.RATE_8,
                                new BigDecimal("25000"),
                                null, null, null, null));

                assertEquals(HttpStatus.CREATED, response.getStatusCode());
                assertEquals("p1", response.getBody().getData().productId());
                ArgumentCaptor<AtomicProductCreateApi.Command> captor = ArgumentCaptor
                                .forClass(AtomicProductCreateApi.Command.class);
                verify(atomic).create(captor.capture());
                assertEquals("c1", captor.getValue().categoryId());
                assertTrue(captor.getValue().trackInventory(), "bỏ trống trackInventory mặc định theo dõi tồn");
                org.junit.jupiter.api.Assertions.assertNull(captor.getValue().priceTaxBasis(),
                                "bỏ trống để AtomicProductCreateApiImpl áp mặc định INCLUSIVE_TAX");
        }

        @Test
        void updateAndDeactivateDelegateToProductWriteApi() {
                when(write.updateProduct(eq("p1"), any())).thenReturn(ProductSummaryResponse.builder()
                                .productId("p1").name("Trà").status("ACTIVE").build());

                var updated = controller.update("p1",
                                new ProductUpdateRequest(
                                                "Trà", null, null, null, null, null,
                                                null, null, null));

                assertEquals("Trà", updated.getBody().getData().name());
                ArgumentCaptor<UpdateProductRequest> captor = ArgumentCaptor.forClass(UpdateProductRequest.class);
                verify(write).updateProduct(eq("p1"), captor.capture());
                assertEquals("Trà", captor.getValue().name());

                var deactivated = controller.deactivate("p1");
                verify(write).inActiveProduct("p1");
                assertEquals("INACTIVE", deactivated.getBody().getData().status());
        }

        @Test
        void mutationsRequireExactOperationPermissionsAndDtoHasNoMerchantId() {
                for (String method : new String[] { "create", "update", "deactivate" }) {
                        RequirePermission permission = Arrays.stream(ProductController.class.getDeclaredMethods())
                                        .filter(m -> m.getName().equals(method)).findFirst().orElseThrow()
                                        .getAnnotation(RequirePermission.class);
                        assertEquals("create".equals(method)
                                        ? java.util.Set.of("PRODUCT_CREATE", "PRODUCT_MANAGEMENT")
                                        : java.util.Set.of("PRODUCT_MANAGEMENT"),
                                        java.util.Set.copyOf(Arrays.asList(permission.action().split(","))), method);
                        assertEquals("PRODUCT", permission.resourceType(), method);
                }
                assertTrue(Arrays.stream(ProductCreateRequest.class.getRecordComponents())
                                .noneMatch(c -> c.getName().equals("merchantId") || c.getName().equals("storeId")));
                assertTrue(Arrays.stream(ProductUpdateRequest.class.getRecordComponents())
                                .noneMatch(c -> c.getName().equals("merchantId") || c.getName().equals("storeId")));
        }
}
