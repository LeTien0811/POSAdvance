package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.RoleScope;
import org.springframework.stereotype.Service;

@Service
public class RbacPolicy {
    // Giá trị grant_classification (V5_82). null = chưa phân loại.
    public static final String REDELEGABLE = "REDELEGABLE";
    public static final String PROTECTED = "PROTECTED";
    public static final String SERVICE_ONLY = "SERVICE_ONLY";
    public static final String SYSTEM_ONLY = "SYSTEM_ONLY";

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
     * Scope đã phân loại và không thuộc hệ thống. Đây chỉ là điều kiện phạm
     * vi, KHÔNG còn là tiêu chí delegable: permissionScope không tương đương
     * delegable (DEC-AUTH-02). SYSTEM là system-only, null là dữ liệu cũ
     * chưa phân loại — cả hai fail-closed, không cấp cho Role nghiệp vụ.
     */
    public boolean isClassifiedBusinessScope(PermissionScope permissionScope) {
        return permissionScope != null && permissionScope != PermissionScope.SYSTEM;
    }

    /**
     * Ủy quyền lại (redelegate) đọc cột delegable tường minh (V5_77):
     * chỉ true mới được redelegate và xuất hiện trong catalog chọn quyền.
     * null (chưa phân loại/legacy) hoặc false đều fail-closed. Scope SYSTEM
     * hoặc chưa phân loại không bao giờ redelegate được dù cột có true.
     */
    public boolean isRedelegable(Boolean delegable, PermissionScope permissionScope) {
        return isRedelegable(null, delegable, permissionScope);
    }

    /**
     * Redelegate theo grant_classification khi đã phân loại; chỉ khi
     * classification null mới fallback cột delegable V5_77 (chuyển tiếp,
     * chờ backfill đầy đủ). PROTECTED/SERVICE_ONLY/SYSTEM_ONLY không bao
     * giờ redelegate được dù delegable có true do dữ liệu lệch.
     */
    public boolean isRedelegable(String grantClassification, Boolean delegable,
            PermissionScope permissionScope) {
        if (!isClassifiedBusinessScope(permissionScope)) return false;
        if (grantClassification != null) return REDELEGABLE.equals(grantClassification);
        return Boolean.TRUE.equals(delegable);
    }

    /** Actor hiện tại có cấp mới được permission này không (chưa xét scope Role đích). */
    public boolean isGrantableForActor(String grantClassification, Boolean delegable,
            PermissionScope permissionScope, boolean verifiedOwner) {
        if (!isClassifiedBusinessScope(permissionScope)) return false;
        if (grantClassification != null) {
            return REDELEGABLE.equals(grantClassification)
                    || (PROTECTED.equals(grantClassification) && verifiedOwner);
        }
        // Fallback chuyển tiếp khi chưa có classification: delegable=true
        // quản lý cấp được; false chỉ Owner (hành vi REVIEW-03). Sau khi
        // backfill xong, false chưa phân loại sẽ thành NULL classification
        // và bị chặn ở nhánh trên thay vì mặc định protected.
        return Boolean.TRUE.equals(delegable)
                || (Boolean.FALSE.equals(delegable) && verifiedOwner);
    }

    /** Danh sách scope eligible cho Role đích trong phạm vi của actor. */
    public java.util.List<PermissionScope> eligiblePermissionScopes(
            MembershipScope memberScope, RoleScope roleScope) {
        java.util.List<PermissionScope> eligible = new java.util.ArrayList<>();
        for (PermissionScope scope : PermissionScope.values()) {
            if (isClassifiedBusinessScope(scope)
                    && isPermissionScopeAllowed(memberScope, roleScope, scope)) {
                eligible.add(scope);
            }
        }
        return java.util.List.copyOf(eligible);
    }

    /**
     * Điều kiện cấp quyền (grant) vào Role nghiệp vụ, tách khỏi redelegate:
     * - Quyền delegable=true: cấp được trong scope eligible.
     * - Quyền nhạy cảm delegable=false/null nhưng scope đã phân loại, không
     *   SYSTEM: vẫn cấp được qua đường protected grant (DEC-AUTH-03/07 —
     *   non-delegable không có nghĩa Owner-only vĩnh viễn), nhưng KHÔNG tự
     *   trở thành redelegable và không hiện trong catalog chọn quyền.
     * Đường protected grant được bảo vệ bởi kiểm tra actor hiện hữu ở caller
     * (BusinessRoleManagementService.lockActor: ROLE_MANAGEMENT + tenant
     * match); CurrentActorContext hiện chưa có cờ Owner riêng nên policy
     * không tự suy diễn danh tính Owner — caller chịu trách nhiệm xác minh
     * actor được phép grant trước khi gọi. SYSTEM/chưa phân loại luôn bị chặn.
     */
    public boolean canGrantPermission(
            boolean canManageRoles,
            boolean verifiedOwner,
            MembershipScope memberScope,
            RoleScope roleScope,
            PermissionScope permissionScope,
            Boolean delegable) {
        return canGrantPermission(canManageRoles, verifiedOwner, memberScope, roleScope,
                permissionScope, delegable, null);
    }

    /**
     * Grant mới theo grant_classification (REVIEW-04): REDELEGABLE quản lý
     * Role cấp được; PROTECTED chỉ Owner đã xác minh; SERVICE_ONLY,
     * SYSTEM_ONLY và null (chưa phân loại) không ai cấp được cho Role
     * nghiệp vụ. Classification null mới fallback delegable như
     * isGrantableForActor. Assignment hiện hữu không đổi khi cập nhật Role
     * được bảo toàn ở BusinessRoleManagementService, không qua đường này.
     */
    public boolean canGrantPermission(
            boolean canManageRoles,
            boolean verifiedOwner,
            MembershipScope memberScope,
            RoleScope roleScope,
            PermissionScope permissionScope,
            Boolean delegable,
            String grantClassification) {
        if (!canManageRoles || !isPermissionScopeAllowed(memberScope, roleScope, permissionScope)) {
            return false;
        }
        return isGrantableForActor(grantClassification, delegable, permissionScope, verifiedOwner);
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
