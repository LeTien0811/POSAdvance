package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtomicProductCreateValidationTest {

    private AtomicProductCreateApi.Command command(ProductKind kind, boolean trackInventory) {
        return new AtomicProductCreateApi.Command(
                "San pham", null, null, null, "PCS", "cat-1", trackInventory,
                VatClassification.values()[0], BigDecimal.TEN, null, "VND", kind);
    }

    @Test
    void serviceWithInventoryTrackingRejectedAtAtomicCreate() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> AtomicProductCreateApiImpl.validateCommand(command(ProductKind.SERVICE, true)));
        org.junit.jupiter.api.Assertions.assertTrue(String.valueOf(ex.getMessage())
                .contains("SERVICE_INVENTORY_TRACKING_NOT_ALLOWED"));
    }

    @Test
    void serviceWithoutTrackingAndGoodsWithTrackingAccepted() {
        assertDoesNotThrow(() -> AtomicProductCreateApiImpl.validateCommand(command(ProductKind.SERVICE, false)));
        assertDoesNotThrow(() -> AtomicProductCreateApiImpl.validateCommand(command(ProductKind.GOODS, true)));
    }

    private ProductCapabilityService.ProductKindCapability capability(
            boolean configured, List<ProductKind> allowed, ProductKind defaultKind) {
        return new ProductCapabilityService.ProductKindCapability(
                configured ? "TEST" : "UNCONFIGURED", configured, allowed, defaultKind,
                List.of(), null);
    }

    @Test
    void unconfiguredBusinessCapabilityRejectedFailClosed() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> AtomicProductCreateApiImpl.resolveProductKind(ProductKind.GOODS, true,
                        capability(false, List.of(), null)));
        assertTrue(String.valueOf(ex.getMessage()).contains("BUSINESS_CAPABILITY_UNCONFIGURED"));
    }

    @Test
    void kindOutsideBusinessCapabilityRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> AtomicProductCreateApiImpl.resolveProductKind(ProductKind.SERVICE, false,
                        capability(true, List.of(ProductKind.GOODS), ProductKind.GOODS)));
        assertTrue(String.valueOf(ex.getMessage())
                .contains("PRODUCT_KIND_NOT_ALLOWED_BY_CAPABILITY"));
    }

    @Test
    void mixedCapabilityWithoutExplicitKindRejected() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> AtomicProductCreateApiImpl.resolveProductKind(null, true,
                        capability(true, List.of(ProductKind.GOODS, ProductKind.SERVICE), null)));
        assertTrue(String.valueOf(ex.getMessage()).contains("PRODUCT_KIND_REQUIRED"));
    }

    @Test
    void singleKindCapabilitySuppliesDefaultAndServiceTrackingStillRejected() {
        assertEquals(ProductKind.GOODS, AtomicProductCreateApiImpl.resolveProductKind(
                null, true, capability(true, List.of(ProductKind.GOODS), ProductKind.GOODS)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> AtomicProductCreateApiImpl.resolveProductKind(null, true,
                        capability(true, List.of(ProductKind.SERVICE), ProductKind.SERVICE)));
        assertTrue(String.valueOf(ex.getMessage())
                .contains("SERVICE_INVENTORY_TRACKING_NOT_ALLOWED"));
    }
}
