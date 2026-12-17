package com.posadvance.platform.product.internal.service;

import static org.junit.jupiter.api.Assertions.assertThrows;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.product.api.dto.AdoptProductTemplateRequest;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * COLLAB-02: tổ hợp SERVICE + trackInventory=true bị từ chối tường minh
 * ở server, không phụ thuộc FE tự tắt. Validation chạy trước mọi truy cập
 * DB nên dependency để null vẫn kiểm chứng được.
 */
class ProductTemplateServiceValidationTest {

    private final ProductTemplateService service = new ProductTemplateService(null, null, null);

    @Test
    void serviceWithExplicitInventoryTrackingIsRejected() {
        var request = new AdoptProductTemplateRequest(
                null, null, null, "LAN", Boolean.TRUE,
                VatClassification.RATE_8,
                BigDecimal.valueOf(100_000),
                null, null, ProductKind.SERVICE, null);
        assertThrows(BusinessException.class, () -> service.adopt("tpl-1", request));
    }
}
