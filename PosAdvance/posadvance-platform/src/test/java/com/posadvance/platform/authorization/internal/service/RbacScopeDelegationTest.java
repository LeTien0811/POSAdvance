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
    void groupRoleMayIncludeStorePermissionWithoutMappingBusinessScope() {
        assertTrue(policy.canIncludePermissionInRole(true, MembershipScope.GROUP, RoleScope.GROUP,
                PermissionScope.STORE));
        assertFalse(policy.canIncludePermissionInRole(true, MembershipScope.GROUP, RoleScope.GROUP,
                PermissionScope.BUSINESS));
    }
}
