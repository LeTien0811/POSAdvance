package com.posadvance.platform.authorization.api.permission;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Expand quyền hiệu lực dùng chung cho DTO WorkingContext và lớp enforce API
 * (WC-03): MANAGE bao gồm READ theo chuẩn Owner 2026-12-18.
 *
 * Chỉ áp dụng cho cặp mã chuẩn mới đã có cả hai mã trong catalogue
 * (MEMBER, MEMBER_ROLE, SYSTEM_MEMBER, CATEGORY, SYSTEM_CATEGORY,
 * PRODUCT, SYSTEM_PRODUCT, UOM, SYSTEM_UOM, SYSTEM_VAT, PRICING,
 * PROMOTION).
 * Không cắt chuỗi mù quáng với mã legacy
 * (ví dụ STAFF_MANAGE/STAFF_READ chưa được Owner chốt ngữ nghĩa bao gồm),
 * tránh tự cấp quyền đọc ngoài quyết định.
 */
public final class EffectivePermissions {

    private static final Map<String, String> MANAGE_INCLUDES_READ = Map.ofEntries(
            Map.entry("MEMBER_MANAGE", "MEMBER_READ"),
            Map.entry("MEMBER_ROLE_MANAGE", "MEMBER_ROLE_READ"),
            Map.entry("SYSTEM_MEMBER_MANAGE", "SYSTEM_MEMBER_READ"),
            // Commit 1 Category đợt 1 (V5_137): cặp chuẩn Category hai miền.
            Map.entry("CATEGORY_MANAGE", "CATEGORY_READ"),
            Map.entry("SYSTEM_CATEGORY_MANAGE", "SYSTEM_CATEGORY_READ"),
            // Media Dot 2 Commit 1a (V5_140): cap chuan Product hai mien.
            Map.entry("PRODUCT_MANAGE", "PRODUCT_READ"),
            Map.entry("SYSTEM_PRODUCT_MANAGE", "SYSTEM_PRODUCT_READ"),
            // Dot 3A Commit 1 (V5_142): ba cap chuan UOM/VAT hai mien.
            Map.entry("UOM_MANAGE", "UOM_READ"),
            Map.entry("SYSTEM_UOM_MANAGE", "SYSTEM_UOM_READ"),
            Map.entry("SYSTEM_VAT_MANAGE", "SYSTEM_VAT_READ"),
            // Dot 3B Commit 1 (V5_143): dieu chinh cai dat Diem bao gom doc.
            Map.entry("STORE_PRODUCT_OVERRIDE", "STORE_PRODUCT_READ"),
            // Dot 4 Commit 1 (V5_145): quan ly gia bao gom doc gia.
            Map.entry("PRICING_MANAGE", "PRICING_READ"),
            // Đợt 5 Commit 1 (V5_147): quản lý khuyến mãi bao gồm đọc.
            Map.entry("PROMOTION_MANAGE", "PROMOTION_READ"));

    private EffectivePermissions() {
    }

    /** Tập mã hiệu lực: mã được cấp thật cộng mã READ suy ra từ MANAGE chuẩn. */
    public static List<String> expand(Collection<String> grantedCodes) {
        var effective = new LinkedHashSet<String>();
        if (grantedCodes != null) {
            for (String code : grantedCodes) {
                if (code != null && !code.isBlank()) {
                    effective.add(code);
                }
            }
        }
        for (String code : List.copyOf(effective)) {
            String read = MANAGE_INCLUDES_READ.get(code);
            if (read != null) {
                effective.add(read);
            }
        }
        return List.copyOf(effective);
    }

    /**
     * Enforce: action được thỏa nếu cấp trực tiếp hoặc suy ra từ MANAGE chuẩn.
     * So khớp exact match như code cũ ở AuthorizationApiImpl, không
     * ignore-case: mã legacy hoa/thường khác nhau vẫn là hai mã khác nhau.
     */
    public static boolean satisfies(Collection<String> grantedCodes, String action) {
        if (action == null || grantedCodes == null) {
            return false;
        }
        return expand(grantedCodes).contains(action);
    }
}
