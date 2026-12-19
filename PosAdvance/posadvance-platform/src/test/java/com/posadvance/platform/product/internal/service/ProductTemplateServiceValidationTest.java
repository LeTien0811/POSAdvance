package com.posadvance.platform.product.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.posadvance.platform.product.internal.web.ProductTemplateController;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

/**
 * Dot 3B Commit 5 (DEC-PROD-01): endpoint ghi cu
 * POST /api/v1/product-templates/{templateId}/adopt da go sau audit
 * caller sach (FE dung POST /api/v1/products/adopt); chi con duong
 * doc GET tuong thich tren mo hinh mot bang. SERVICE +
 * trackInventory van bi chan o duong ghi chinh thuc
 * (CustomerProductServiceTest.serviceWithTrackInventoryIs400).
 * Muse-side NOT_RUN.
 */
class ProductTemplateServiceValidationTest {

    @Test
    void legacyTemplateEndpointIsReadOnly() {
        var methods = Arrays.asList(
                ProductTemplateController.class.getDeclaredMethods());
        assertEquals(1, methods.stream()
                .filter(m -> m.isAnnotationPresent(GetMapping.class)).count());
        assertTrue(methods.stream().noneMatch(m ->
                m.isAnnotationPresent(PostMapping.class)
                        || m.isAnnotationPresent(PutMapping.class)
                        || m.isAnnotationPresent(PatchMapping.class)
                        || m.isAnnotationPresent(DeleteMapping.class)));
        assertTrue(Arrays.stream(ProductTemplateService.class
                        .getDeclaredMethods())
                .noneMatch(m -> m.getName().equals("adopt")));
    }
}
