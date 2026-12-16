package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.RoleScope;
import org.springframework.stereotype.Service;

@Service
public class RbacPolicy {
    /** Chỉ áp dụng cho context Merchant độc lập, chưa cấp quyền cho Group. */
    public boolean validRoleOwner(boolean initial, String ownerScope, String ownerId, String merchantId,
            String groupId) {
        if (initial) return "SYSTEM".equals(ownerScope) && ownerId == null;
        if (groupId != null) return "GROUP".equals(ownerScope) && groupId.equals(ownerId);
        return "MERCHANT".equals(ownerScope) && merchantId != null && merchantId.equals(ownerId);
    }
    private boolean isRoleScopeAllowed(MembershipScope memberScope, RoleScope roleScope) {
        if (memberScope == MembershipScope.GROUP) {
            return roleScope == RoleScope.GROUP || roleScope == RoleScope.MERCHANT || roleScope == RoleScope.STORE;
        }
        if (memberScope == MembershipScope.BUSINESS) {
            return roleScope == RoleScope.BUSINESS || roleScope == RoleScope.MERCHANT || roleScope == RoleScope.STORE;
        }
        if (memberScope == MembershipScope.MERCHANT) {
            return roleScope == RoleScope.MERCHANT || roleScope == RoleScope.STORE;
        }
        if (memberScope == MembershipScope.STORE) {
            return roleScope == RoleScope.STORE;
        }
        return false;
    }

    /**
     * Caller phải xác minh danh tính, quyền quản lý Role và phạm vi Merchant/Store.
     */
    public boolean canAssignRole(
            boolean canManageRoles,
            String actorMembershipId,
            String targetMembershipId,
            MembershipScope memberScope,
            RoleScope roleScope) {
        if (!canManageRoles || actorMembershipId == null || actorMembershipId.isBlank()
                || targetMembershipId == null || targetMembershipId.isBlank()
                || actorMembershipId.equals(targetMembershipId) || memberScope == null || roleScope == null) {
            return false;
        }
        return isRoleScopeAllowed(memberScope, roleScope);
    }

    /**
     * Chỉ so sánh scope; caller vẫn phải xác minh identity, assignment và quyền
     * trên tài nguyên.
     */
    public boolean isPermissionScopeAllowed(
            MembershipScope memberScope,
            RoleScope roleScope,
            PermissionScope permissionScope) {
        if (memberScope == null || roleScope == null || permissionScope == null) {
            return false;
        }

        if (!isRoleScopeAllowed(memberScope, roleScope)) {
            return false;
        }

        if (roleScope == RoleScope.GROUP) {
            return permissionScope == PermissionScope.GROUP || permissionScope == PermissionScope.MERCHANT
                    || permissionScope == PermissionScope.STORE;
        }
        if (roleScope == RoleScope.BUSINESS) {
            // Role doanh nghiệp không được chứa quyền hệ thống (SYSTEM) hay quyền
            // Group; trước đây nhánh này trả true cho mọi scope, kể cả SYSTEM.
            return permissionScope == PermissionScope.BUSINESS
                    || permissionScope == PermissionScope.MERCHANT
                    || permissionScope == PermissionScope.STORE;
        }
        if (roleScope == RoleScope.MERCHANT) {
            return permissionScope == PermissionScope.MERCHANT || permissionScope == PermissionScope.STORE;
        }
        if (roleScope == RoleScope.STORE) {
            return permissionScope == PermissionScope.STORE;
        }
        return false;
    }

    /**
     * Permission chỉ được ủy quyền (delegable) khi đã phân loại scope và không
     * thuộc phạm vi hệ thống. Hệ thống chưa có cột delegable riêng trong DB nên
     * suy ra fail-closed từ permissionScope: SYSTEM là system-only, null là dữ
     * liệu cũ chưa phân loại nên không được cấp cho Role nghiệp vụ.
     */
    public boolean isDelegablePermissionScope(PermissionScope permissionScope) {
        return permissionScope != null && permissionScope != PermissionScope.SYSTEM;
    }

    /** Danh sách scope được phép chọn cho Role đích trong phạm vi ủy quyền của actor. */
    public java.util.List<PermissionScope> delegablePermissionScopes(
            MembershipScope memberScope, RoleScope roleScope) {
        java.util.List<PermissionScope> eligible = new java.util.ArrayList<>();
        for (PermissionScope scope : PermissionScope.values()) {
            if (isDelegablePermissionScope(scope)
                    && isPermissionScopeAllowed(memberScope, roleScope, scope)) {
                eligible.add(scope);
            }
        }
        return java.util.List.copyOf(eligible);
    }

    /** Caller phải xác minh quyền quản lý Role, actor và tenant trước khi gọi. */
    public boolean canIncludePermissionInRole(
            boolean canManageRoles,
            MembershipScope memberScope,
            RoleScope roleScope,
            PermissionScope permissionScope) {
        if (!canManageRoles) {
            return false;
        }

        // Người quản lý được chọn quyền phù hợp phạm vi, kể cả quyền bản thân chưa sở
        // hữu.
        return isPermissionScopeAllowed(memberScope, roleScope, permissionScope);
    }
}
