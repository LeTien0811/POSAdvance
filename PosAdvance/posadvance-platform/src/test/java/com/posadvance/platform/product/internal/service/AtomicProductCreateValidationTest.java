package com.posadvance.platform.product.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.AtomicProductCreateApi;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
}
