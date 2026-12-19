package com.posadvance.platform.authorization.api.permission;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** WC-03: MANAGE bao gồm READ chỉ với cặp mã chuẩn, so khớp exact match. */
class EffectivePermissionsTest {

    @Test
    void manageSatisfiesReadButNotReverse() {
        assertTrue(EffectivePermissions.satisfies(List.of("MEMBER_MANAGE"), "MEMBER_READ"));
        assertTrue(EffectivePermissions.satisfies(List.of("SYSTEM_MEMBER_MANAGE"), "SYSTEM_MEMBER_READ"));
        assertFalse(EffectivePermissions.satisfies(List.of("MEMBER_READ"), "MEMBER_MANAGE"));
        assertTrue(EffectivePermissions.satisfies(List.of("MEMBER_ROLE_MANAGE"), "MEMBER_ROLE_READ"));
        assertFalse(EffectivePermissions.satisfies(List.of("MEMBER_ROLE_READ"), "MEMBER_ROLE_MANAGE"));
        // Commit 1 Category đợt 1: cặp chuẩn Category hai miền.
        assertTrue(EffectivePermissions.satisfies(List.of("CATEGORY_MANAGE"), "CATEGORY_READ"));
        assertFalse(EffectivePermissions.satisfies(List.of("CATEGORY_READ"), "CATEGORY_MANAGE"));
        assertTrue(EffectivePermissions.satisfies(
                List.of("SYSTEM_CATEGORY_MANAGE"), "SYSTEM_CATEGORY_READ"));
        assertFalse(EffectivePermissions.satisfies(
                List.of("SYSTEM_CATEGORY_READ"), "SYSTEM_CATEGORY_MANAGE"));
        // Legacy MANAGEMENT không tự suy ra READ chuẩn.
        assertFalse(EffectivePermissions.satisfies(List.of("CATEGORY_MANAGEMENT"), "CATEGORY_READ"));
        // Đợt 4 Commit 1 (V5_145): PRICING_MANAGE bao gồm PRICING_READ.
        assertTrue(EffectivePermissions.satisfies(List.of("PRICING_MANAGE"), "PRICING_READ"));
        assertFalse(EffectivePermissions.satisfies(List.of("PRICING_READ"), "PRICING_MANAGE"));
        assertFalse(EffectivePermissions.satisfies(List.of("PRICE_MANAGEMENT"), "PRICING_READ"));
        // Đợt 5 Commit 1 (V5_147): PROMOTION_MANAGE bao gồm PROMOTION_READ.
        assertTrue(EffectivePermissions.satisfies(List.of("PROMOTION_MANAGE"), "PROMOTION_READ"));
        assertFalse(EffectivePermissions.satisfies(List.of("PROMOTION_READ"), "PROMOTION_MANAGE"));
        assertFalse(EffectivePermissions.satisfies(List.of("PROMOTION_MANAGEMENT"), "PROMOTION_READ"));
    }

    @Test
    void legacyAndMixedCaseCodesAreNotExpanded() {
        assertFalse(EffectivePermissions.satisfies(List.of("STAFF_MANAGE"), "STAFF_READ"));
        assertFalse(EffectivePermissions.satisfies(List.of("member_manage"), "MEMBER_READ"));
        assertTrue(EffectivePermissions.satisfies(List.of("member_manage"), "member_manage"));
    }
}
