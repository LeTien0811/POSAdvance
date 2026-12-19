package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.RoleScope;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RbacScopeDelegationTest {
    private final RbacPolicy policy = new RbacPolicy();

    @Test
    void merchantManagerCanIncludeStorePermissionWithoutRequiringSamePermission() {
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.MERCHANT,
                RoleScope.STORE, PermissionScope.STORE));
    }

    @Test
    void storeManagerCannotIncludeMerchantPermission() {
        assertFalse(policy.canIncludePermissionInRole(true, MembershipScope.STORE,
                RoleScope.STORE, PermissionScope.MERCHANT));
    }

    @Test
    void roleManagementPermissionIsRequired() {
        assertFalse(policy.canIncludePermissionInRole(false, MembershipScope.MERCHANT,
                RoleScope.STORE, PermissionScope.STORE));
    }

    @Test
    void managerCannotAssignRoleToSelf() {
        assertFalse(policy.canAssignRole(true, "member", "member", MembershipScope.STORE, RoleScope.STORE));
    }

    @Test
    void systemOnlyAndUnclassifiedPermissionsAreNotDelegable() {
        // Quyền SYSTEM là system-only; scope null là dữ liệu chưa phân loại.
        assertFalse(policy.isClassifiedBusinessScope(PermissionScope.SYSTEM));
        assertFalse(policy.isClassifiedBusinessScope(null));
        assertTrue(policy.isClassifiedBusinessScope(PermissionScope.MERCHANT));
    }

    @Test
    void nullClassificationNeverRedelegableRegardlessDelegable() {
        // REVIEW-05: chưa phân loại (classification null) không redelegate
        // được, bất kể cột delegable true/false/null — không còn fallback.
        assertFalse(policy.isRedelegable(null, true, PermissionScope.MERCHANT));
        assertFalse(policy.isRedelegable(null, false, PermissionScope.MERCHANT));
        assertFalse(policy.isRedelegable(null, null, PermissionScope.MERCHANT));
        // Overload không classification cũng luôn fail-closed.
        assertFalse(policy.isRedelegable(true, PermissionScope.MERCHANT));
        assertFalse(policy.isRedelegable(false, PermissionScope.MERCHANT));
        assertFalse(policy.isRedelegable(null, PermissionScope.MERCHANT));
        // Chỉ REDELEGABLE mới redelegate; scope SYSTEM/null luôn chặn.
        assertTrue(policy.isRedelegable(RbacPolicy.REDELEGABLE, false, PermissionScope.MERCHANT));
        assertFalse(policy.isRedelegable(RbacPolicy.REDELEGABLE, true, PermissionScope.SYSTEM));
        assertFalse(policy.isRedelegable(RbacPolicy.REDELEGABLE, true, null));
    }

    @Test
    void protectedGrantRequiresVerifiedOwner() {
        // PROTECTED đã phân loại: chỉ Owner đã xác minh mới cấp mới được;
        // role manager thường bị chặn kể cả gọi API trực tiếp.
        assertTrue(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false, RbacPolicy.PROTECTED));
        assertFalse(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false, RbacPolicy.PROTECTED));
        assertFalse(policy.isRedelegable(RbacPolicy.PROTECTED, false, PermissionScope.MERCHANT));
        // REDELEGABLE: role manager cấp được, không cần Owner.
        assertTrue(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, RbacPolicy.REDELEGABLE));
        // REVIEW-05: classification null không ai cấp mới được — kể cả
        // Owner, bất kể delegable true hay false (không fallback cột).
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, null));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false, null));
        assertFalse(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, null));
        assertFalse(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false, null));
        // Overload không classification cũng fail-closed với cả hai giá trị.
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false));
        // SYSTEM luôn bị chặn; không có ROLE_MANAGEMENT luôn bị chặn.
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.SYSTEM, true, RbacPolicy.REDELEGABLE));
        assertFalse(policy.canGrantPermission(false, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, RbacPolicy.REDELEGABLE));
    }

    @Test
    void businessRoleCannotIncludeSystemOrGroupPermission() {
        assertFalse(policy.canIncludePermissionInRole(true, MembershipScope.BUSINESS,
                RoleScope.BUSINESS, PermissionScope.SYSTEM));
        assertFalse(policy.canIncludePermissionInRole(true, MembershipScope.BUSINESS,
                RoleScope.BUSINESS, PermissionScope.GROUP));
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.BUSINESS,
                RoleScope.BUSINESS, PermissionScope.BUSINESS));
    }

    @Test
    void eligibleScopesAreLimitedToActorAndTargetRole() {
        // Actor Merchant tạo Role Store: quyền STORE và BUSINESS dùng chung.
        org.junit.jupiter.api.Assertions.assertEquals(
                java.util.List.of(PermissionScope.STORE, PermissionScope.BUSINESS),
                policy.eligiblePermissionScopes(MembershipScope.MERCHANT, RoleScope.STORE));
        // Actor Store không tạo được Role Merchant nên không có quyền nào eligible.
        assertTrue(policy.eligiblePermissionScopes(MembershipScope.STORE, RoleScope.MERCHANT)
                .isEmpty());
        // Actor hệ thống không ủy quyền được permission nghiệp vụ qua catalog này.
        assertTrue(policy.eligiblePermissionScopes(MembershipScope.SYSTEM, RoleScope.MERCHANT)
                .isEmpty());
    }

    @Test
    void groupRoleMayIncludeStoreAndBusinessPermission() {
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.GROUP, RoleScope.GROUP,
                PermissionScope.STORE));
        // BUSINESS (họ MEMBER_*/MEMBER_ROLE_*) dùng chung mọi context nghiệp vụ;
        // SYSTEM vẫn bị chặn ở test trên.
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.GROUP, RoleScope.GROUP,
                PermissionScope.BUSINESS));
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.MERCHANT, RoleScope.MERCHANT,
                PermissionScope.BUSINESS));
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.STORE, RoleScope.STORE,
                PermissionScope.BUSINESS));
    }

    @Test
    void grantClassificationGovernsGrantAndRedelegate() {
        // REDELEGABLE: quản lý cấp được; PROTECTED: chỉ Owner.
        assertTrue(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false, RbacPolicy.REDELEGABLE));
        assertFalse(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false, RbacPolicy.PROTECTED));
        assertTrue(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false, RbacPolicy.PROTECTED));
        // SERVICE_ONLY/SYSTEM_ONLY/chưa phân loại (null classification,
        // delegable true/false/null): không ai cấp mới được, kể cả Owner.
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, RbacPolicy.SERVICE_ONLY));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, RbacPolicy.SYSTEM_ONLY));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, null, null));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, null));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false, null));
        // Grantable cho actor cũng fail-closed khi chưa phân loại.
        assertFalse(policy.isGrantableForActor(null, true, PermissionScope.MERCHANT, true));
        assertFalse(policy.isGrantableForActor(null, false, PermissionScope.MERCHANT, true));
        // Classification thắng delegable lệch: PROTECTED không redelegate.
        assertFalse(policy.isRedelegable(RbacPolicy.PROTECTED, true, PermissionScope.MERCHANT));
        assertTrue(policy.isRedelegable(RbacPolicy.REDELEGABLE, false, PermissionScope.MERCHANT));
    }
}
