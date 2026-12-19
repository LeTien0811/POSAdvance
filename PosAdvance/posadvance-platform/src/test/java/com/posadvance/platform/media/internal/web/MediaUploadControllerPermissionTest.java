package com.posadvance.platform.media.internal.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.multipart.MultipartFile;

import com.posadvance.platform.common.security.RequirePermission;

/**
 * Media Đợt 2 Commit 1b: ma trận quyền hai endpoint upload.
 * Chưa chạy phía Muse (NOT_RUN).
 */
class MediaUploadControllerPermissionTest {

    @Test
    void systemEndpointRequiresSystemProductManage() throws Exception {
        var method = MediaUploadController.class.getMethod("uploadSystemImage",
                MultipartFile.class, String.class);
        assertEquals("SYSTEM_PRODUCT_MANAGE",
                method.getAnnotation(RequirePermission.class).action());
        assertTrue(method.getAnnotation(PostMapping.class).value()[0]
                .equals("/api/v1/system/media/product-images"));
    }

    @Test
    void merchantEndpointAnyOfLegacyAndCanonical() throws Exception {
        var method = MediaUploadController.class.getMethod("uploadMerchantImage",
                MultipartFile.class, String.class);
        assertEquals("PRODUCT_MANAGE,PRODUCT_MANAGEMENT,PRODUCT_CREATE,PRODUCT_UPDATE",
                method.getAnnotation(RequirePermission.class).action());
        assertTrue(method.getAnnotation(PostMapping.class).value()[0]
                .equals("/api/v1/media/product-images"));
    }
}
