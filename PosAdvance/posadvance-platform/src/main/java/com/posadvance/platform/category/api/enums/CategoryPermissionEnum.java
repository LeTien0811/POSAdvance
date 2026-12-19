package com.posadvance.platform.category.api.enums;

public enum CategoryPermissionEnum {
    // Codes match the frontend permission contract (permissions.ts, SQL SSOT
    // posadvance_permission_seed_v2.sql). Seed/grants are owned by the
    // authorization module; until seeded, @RequirePermission fails closed.
    CATEGORY_READ, // Quyen doc danh muc chuan (MERCHANT/REDELEGABLE)
    CATEGORY_MANAGE, // Quyen quan ly danh muc chuan (MERCHANT/REDELEGABLE, V5_137)
    SYSTEM_CATEGORY_READ, // Quyen doc danh muc he thong (SYSTEM/SYSTEM_ONLY, V5_137)
    SYSTEM_CATEGORY_MANAGE, // Quyen quan ly danh muc he thong (SYSTEM/SYSTEM_ONLY, V5_137)
    CATEGORY_CATALOG, // Quyen doc danh muc (legacy, song song qua UAT)
    CATEGORY_MANAGEMENT, // Quyen quan ly danh muc (legacy, song song qua UAT)
    CATEGORY_ADOPTION, // Quyen nhan/lien ket danh muc SYSTEM ve Merchant (legacy; adopt da dut diem V5_137)
    @Deprecated
    CATEGORY_DIRECTORY // Legacy alias, khong dung cho endpoint moi
}
