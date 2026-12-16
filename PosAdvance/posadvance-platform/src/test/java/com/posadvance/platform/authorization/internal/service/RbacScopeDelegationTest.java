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
        assertFalse(policy.isDelegablePermissionScope(PermissionScope.SYSTEM));
        assertFalse(policy.isDelegablePermissionScope(null));
        assertTrue(policy.isDelegablePermissionScope(PermissionScope.MERCHANT));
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
    void delegableScopesAreLimitedToActorAndTargetRole() {
        // Actor Merchant tạo Role Store: chỉ chọn được quyền STORE.
        org.junit.jupiter.api.Assertions.assertEquals(
                java.util.List.of(PermissionScope.STORE),
                policy.delegablePermissionScopes(MembershipScope.MERCHANT, RoleScope.STORE));
        // Actor Store không tạo được Role Merchant nên không có quyền nào eligible.
        assertTrue(policy.delegablePermissionScopes(MembershipScope.STORE, RoleScope.MERCHANT)
                .isEmpty());
        // Actor hệ thống không ủy quyền được permission nghiệp vụ qua catalog này.
        assertTrue(policy.delegablePermissionScopes(MembershipScope.SYSTEM, RoleScope.MERCHANT)
                .isEmpty());
    }

    @Test
    void groupRoleMayIncludeStorePermissionWithoutMappingBusinessScope() {
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.GROUP, RoleScope.GROUP,
                PermissionScope.STORE));
        assertFalse(policy.canIncludePermissionInRole(true, MembershipScope.GROUP, RoleScope.GROUP,
                PermissionScope.BUSINESS));
    }
}
