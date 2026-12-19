package com.posadvance.platform.media.internal.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.posadvance.platform.authorization.api.permission.EffectivePermissions;
import com.posadvance.platform.authorization.api.workspace.ViewActionCatalogue;

/**
 * Media Đợt 2 Commit 1a: MANAGE -&gt; READ hai cặp Product và
 * ViewActionCatalogue đồng bộ mã mới V5_140. Chưa chạy phía Muse
 * (NOT_RUN).
 */
class MediaPermissionCatalogueTest {

    @Test
    void productManageIncludesRead() {
        assertTrue(EffectivePermissions.satisfies(
                Set.of("PRODUCT_MANAGE"), "PRODUCT_READ"));
        assertTrue(EffectivePermissions.satisfies(
                Set.of("SYSTEM_PRODUCT_MANAGE"), "SYSTEM_PRODUCT_READ"));
    }

    @Test
    void merchantViewFromProductManage() {
        boolean found = ViewActionCatalogue.merchantBusinessPermissionViews().stream()
                .anyMatch(v -> v.permission().equals("PRODUCT_MANAGE")
                        && v.viewId().equals("PRODUCTS")
                        && v.action().equals("PRODUCT_MANAGEMENT"));
        assertTrue(found);
    }

    @Test
    void systemViewFromSystemProductManage() {
        boolean found = ViewActionCatalogue.systemViews(Set.of("SYSTEM_PRODUCT_MANAGE"))
                .stream()
                .anyMatch(v -> v.id().equals("SYSTEM_PRODUCTS")
                        && v.actions().contains("MANAGE"));
        assertTrue(found);
    }
}
