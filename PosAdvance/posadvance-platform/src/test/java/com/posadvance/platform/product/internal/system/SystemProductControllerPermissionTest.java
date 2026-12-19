package com.posadvance.platform.product.internal.system;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.product.internal.system.SystemProductController.ChangeStatusRequest;
import com.posadvance.platform.product.internal.system.SystemProductService.UpsertSystemProductRequest;

/**
 * Dot 3B Commit 2b: ma tran quyen/route System Product. Doc
 * SYSTEM_PRODUCT_READ/MANAGE, ghi chi SYSTEM_PRODUCT_MANAGE,
 * resourceType SYSTEM_PRODUCT da dang ky. Muse-side NOT_RUN.
 */
class SystemProductControllerPermissionTest {

    @Test
    void routesAndPermissions() throws Exception {
        assertEquals("/api/v1/system/products",
                SystemProductController.class
                        .getAnnotation(RequestMapping.class).value()[0]);

        var list = SystemProductController.class.getMethod(
                "list", String.class, String.class, String.class, int.class, int.class);
        assertEquals("SYSTEM_PRODUCT_READ,SYSTEM_PRODUCT_MANAGE",
                list.getAnnotation(RequirePermission.class).action());
        assertEquals("SYSTEM_PRODUCT",
                list.getAnnotation(RequirePermission.class).resourceType());

        var detail = SystemProductController.class.getMethod("detail", String.class);
        assertEquals("/{id}", detail.getAnnotation(GetMapping.class).value()[0]);
        assertEquals("id",
                detail.getAnnotation(RequirePermission.class).resourceIdParam());

        var dependencies = SystemProductController.class.getMethod(
                "dependencies", String.class);
        assertEquals("/{id}/dependencies",
                dependencies.getAnnotation(GetMapping.class).value()[0]);

        var adoptions = SystemProductController.class.getMethod(
                "adoptions", String.class);
        assertEquals("/{id}/adoptions",
                adoptions.getAnnotation(GetMapping.class).value()[0]);

        var create = SystemProductController.class.getMethod(
                "create", UpsertSystemProductRequest.class);
        assertEquals("SYSTEM_PRODUCT_MANAGE",
                create.getAnnotation(RequirePermission.class).action());
        assertEquals(0, create.getAnnotation(PostMapping.class).value().length);

        var update = SystemProductController.class.getMethod(
                "update", String.class, UpsertSystemProductRequest.class);
        assertEquals("/{id}", update.getAnnotation(PutMapping.class).value()[0]);
        assertEquals("SYSTEM_PRODUCT_MANAGE",
                update.getAnnotation(RequirePermission.class).action());

        var status = SystemProductController.class.getMethod(
                "changeStatus", String.class, ChangeStatusRequest.class);
        assertEquals("/{id}/status",
                status.getAnnotation(PatchMapping.class).value()[0]);
        assertEquals("SYSTEM_PRODUCT_MANAGE",
                status.getAnnotation(RequirePermission.class).action());
    }

    @Test
    void noHardDeleteEndpoint() {
        for (var method : SystemProductController.class.getDeclaredMethods()) {
            assertEquals(null, method.getAnnotation(DeleteMapping.class),
                    method.getName());
        }
    }
}
