package com.posadvance.platform.iam.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.service.RbacPolicy;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.RoleScope;
import org.junit.jupiter.api.Test;

/**
 * Viết lại từ bản stale tham chiếu kiến trúc không còn tồn tại trong main
 * (MembershipAuthorityService, MerchantStoreBindingApi, MembershipQueryApi,
 * MembershipRolesRepository và RbacPolicy constructor cũ). Ý định kiểm chứng
 * còn căn cứ được giữ trên RbacPolicy thật hiện tại: thành viên scope Store
 * chỉ nhận Role/permission scope Store, không hợp nhất quyền Merchant, và
 * Role phải thuộc đúng chủ sở hữu Merchant/Group. Các ý định về binding,
 * Membership ACTIVE và cutover thuộc module Membership/Merchant và đã có test
 * phạm vi riêng, không lặp lại tại đây. Chỉ là test source, chưa chạy (NOT_RUN).
 */
class NativeStoreRolePolicyContractTest {

    private final RbacPolicy policy = new RbacPolicy();

    @Test
    void storeMemberCanReceiveStoreRoleOnly() {
        assertTrue(policy.canAssignRole(true, "manager", "native",
                MembershipScope.STORE, RoleScope.STORE));
        assertFalse(policy.canAssignRole(true, "manager", "native",
                MembershipScope.STORE, RoleScope.MERCHANT));
        assertFalse(policy.canAssignRole(true, "manager", "native",
                MembershipScope.STORE, RoleScope.GROUP));
    }

    @Test
    void assignmentRequiresManagerAndDifferentTarget() {
        assertFalse(policy.canAssignRole(false, "manager", "native",
                MembershipScope.STORE, RoleScope.STORE));
        assertFalse(policy.canAssignRole(true, "native", "native",
                MembershipScope.STORE, RoleScope.STORE));
        assertFalse(policy.canAssignRole(true, "manager", " ",
                MembershipScope.STORE, RoleScope.STORE));
    }

    @Test
    void storeRoleCannotCarryMerchantPermission() {
        assertTrue(policy.isPermissionScopeAllowed(
                MembershipScope.STORE, RoleScope.STORE, PermissionScope.STORE));
        assertFalse(policy.isPermissionScopeAllowed(
                MembershipScope.STORE, RoleScope.STORE, PermissionScope.MERCHANT));
        assertFalse(policy.canIncludePermissionInRole(true,
                MembershipScope.STORE, RoleScope.MERCHANT, PermissionScope.STORE));
    }

    @Test
    void roleOwnerMustMatchMerchantOrGroupBranch() {
        assertTrue(policy.validRoleOwner(false, "MERCHANT", "merchant", "merchant", null));
        assertFalse(policy.validRoleOwner(false, "MERCHANT", "foreign", "merchant", null));
        assertTrue(policy.validRoleOwner(false, "GROUP", "group", "merchant", "group"));
        assertFalse(policy.validRoleOwner(false, "MERCHANT", "merchant", "merchant", "group"));
        assertTrue(policy.validRoleOwner(true, "SYSTEM", null, "merchant", null));
        assertFalse(policy.validRoleOwner(true, "MERCHANT", "merchant", "merchant", null));
    }
}
