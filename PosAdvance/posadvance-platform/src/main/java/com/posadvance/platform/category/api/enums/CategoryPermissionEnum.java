package com.posadvance.platform.category.api.enums;

public enum CategoryPermissionEnum {
    // Codes match the frontend permission contract (permissions.ts, SQL SSOT
    // posadvance_permission_seed_v2.sql). Seed/grants are owned by the
    // authorization module; until seeded, @RequirePermission fails closed.
    CATEGORY_CATALOG, // Quyen doc danh muc
    CATEGORY_MANAGEMENT, // Quyen quan ly danh muc
    CATEGORY_ADOPTION, // Quyen nhan/lien ket danh muc SYSTEM ve Merchant
    @Deprecated
    CATEGORY_DIRECTORY // Legacy alias, khong dung cho endpoint moi
}
