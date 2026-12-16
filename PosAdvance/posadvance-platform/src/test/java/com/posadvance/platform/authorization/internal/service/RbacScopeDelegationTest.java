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
    void redelegateReadsDelegableColumnFailClosed() {
        // Cột delegable null/false = không redelegate, dù scope hợp lệ.
        assertFalse(policy.isRedelegable(null, PermissionScope.MERCHANT));
        assertFalse(policy.isRedelegable(false, PermissionScope.MERCHANT));
        assertTrue(policy.isRedelegable(true, PermissionScope.MERCHANT));
        // Scope SYSTEM/chưa phân loại không bao giờ redelegate.
        assertFalse(policy.isRedelegable(true, PermissionScope.SYSTEM));
        assertFalse(policy.isRedelegable(true, null));
    }

    @Test
    void protectedGrantRequiresVerifiedOwner() {
        // REVIEW-03: delegable=false chỉ Owner đã xác minh mới cấp được;
        // role manager thường bị chặn kể cả gọi API trực tiếp.
        assertTrue(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false));
        assertFalse(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, false));
        assertFalse(policy.isRedelegable(false, PermissionScope.MERCHANT));
        // delegable=true: role manager cấp được, không cần Owner.
        assertTrue(policy.canGrantPermission(true, false, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true));
        // null chưa phân loại: không ai cấp được, kể cả Owner.
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, null));
        // SYSTEM luôn bị chặn; không có ROLE_MANAGEMENT luôn bị chặn.
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.SYSTEM, true));
        assertFalse(policy.canGrantPermission(false, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true));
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
        // Actor Merchant tạo Role Store: chỉ chọn được quyền STORE.
        org.junit.jupiter.api.Assertions.assertEquals(
                java.util.List.of(PermissionScope.STORE),
                policy.eligiblePermissionScopes(MembershipScope.MERCHANT, RoleScope.STORE));
        // Actor Store không tạo được Role Merchant nên không có quyền nào eligible.
        assertTrue(policy.eligiblePermissionScopes(MembershipScope.STORE, RoleScope.MERCHANT)
                .isEmpty());
        // Actor hệ thống không ủy quyền được permission nghiệp vụ qua catalog này.
        assertTrue(policy.eligiblePermissionScopes(MembershipScope.SYSTEM, RoleScope.MERCHANT)
                .isEmpty());
    }

    @Test
    void groupRoleMayIncludeStorePermissionWithoutMappingBusinessScope() {
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.GROUP, RoleScope.GROUP,
                PermissionScope.STORE));
        assertFalse(policy.canIncludePermissionInRole(true, MembershipScope.GROUP, RoleScope.GROUP,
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
        // SERVICE_ONLY/SYSTEM_ONLY/chưa phân loại (null classification +
        // delegable null): không ai cấp mới được, kể cả Owner.
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, RbacPolicy.SERVICE_ONLY));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, true, RbacPolicy.SYSTEM_ONLY));
        assertFalse(policy.canGrantPermission(true, true, MembershipScope.MERCHANT,
                RoleScope.MERCHANT, PermissionScope.MERCHANT, null, null));
        // Classification thắng delegable lệch: PROTECTED không redelegate.
        assertFalse(policy.isRedelegable(RbacPolicy.PROTECTED, true, PermissionScope.MERCHANT));
        assertTrue(policy.isRedelegable(RbacPolicy.REDELEGABLE, false, PermissionScope.MERCHANT));
    }
}
