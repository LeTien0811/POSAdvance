package com.posadvance.platform.product.internal.service;

import java.util.List;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.Mockito.when;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AtomicProductKindValidationTest {
        @Test
        void rejectsMissingKindBeforePersistence() {
                assertRejected(null, "PRODUCT_KIND_REQUIRED");
        }

        @Test
        void rejectsInventoryForServiceBeforePersistence() {
                assertRejected(
                                ProductKind.SERVICE,
                                "SERVICE_INVENTORY_TRACKING_NOT_ALLOWED");
        }

        private void assertRejected(ProductKind kind, String code) {
                var products = mock(ProductRepository.class);

                var actor = new CurrentActorContext(
                                "MERCHANT", "subject", "member", "merchant", "OWNER");

                var capabilities = mock(ProductCapabilityService.class);
                var units = mock(UnitOfMeasureApi.class);
                var jdbc = mock(JdbcTemplate.class);

                when(capabilities.resolveForMerchant("merchant"))
                                .thenReturn(
                                                new ProductCapabilityService.ProductKindCapability(
                                                                "MIXED",
                                                                true,
                                                                List.of(ProductKind.GOODS, ProductKind.SERVICE),
                                                                null,
                                                                List.of("OTHER"),
                                                                null));

                var service = new AtomicProductCreateApiImpl(
                                products, null, null, null, null, null,
                                () -> actor,
                                capabilities,
                                units,
                                jdbc);

                var command = new AtomicProductCreateApi.Command(
                                "Item", null, null, null, "PCS", "category",
                                true, VatClassification.RATE_8, BigDecimal.TEN,
                                PriceTaxBasis.INCLUSIVE_TAX, "VND", kind);

                assertEquals(code,
                                assertThrows(BusinessException.class,
                                                () -> service.create(command)).getMessage());

                verifyNoInteractions(products);
        }
}
