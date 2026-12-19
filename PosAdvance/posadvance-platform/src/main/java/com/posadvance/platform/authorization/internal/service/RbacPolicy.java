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
            return permissionScope == PermissionScope.GROUP || permissionScope == PermissionScope.BUSINESS
                    || permissionScope == PermissionScope.MERCHANT
                    || permissionScope == PermissionScope.STORE;
        }
        if (roleScope == RoleScope.BUSINESS) {
            // Role doanh nghiệp không được chứa quyền hệ thống (SYSTEM) hay quyền
            // Group; trước đây nhánh này trả true cho mọi scope, kể cả SYSTEM.
            return permissionScope == PermissionScope.BUSINESS
                    || permissionScope == PermissionScope.MERCHANT
                    || permissionScope == PermissionScope.STORE;
        }
        // BUSINESS là phạm vi chức năng nghiệp vụ dùng chung mọi context
        // (họ MEMBER_*/MEMBER_ROLE_*): gắn được vào role GROUP/MERCHANT/STORE,
        // trần cấp vẫn theo grant_classification (PROTECTED chỉ Owner).
        if (roleScope == RoleScope.MERCHANT) {
            return permissionScope == PermissionScope.BUSINESS
                    || permissionScope == PermissionScope.MERCHANT || permissionScope == PermissionScope.STORE;
        }
        if (roleScope == RoleScope.STORE) {
            return permissionScope == PermissionScope.BUSINESS
                    || permissionScope == PermissionScope.STORE;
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
     * Không có grant_classification thì không bao giờ redelegate được
     * (REVIEW-05): cột delegable V5_77 không còn là căn cứ ủy quyền, kể
     * cả khi true. Overload này giữ lại cho tương thích chữ ký và luôn
     * fail-closed; caller phải truyền classification tường minh.
     */
    public boolean isRedelegable(Boolean delegable, PermissionScope permissionScope) {
        return isRedelegable(null, delegable, permissionScope);
    }

    /**
     * Redelegate chỉ theo grant_classification (V5_82): duy nhất
     * REDELEGABLE mới redelegate được. Classification null (chưa phân
     * loại) bị chặn với mọi actor và mọi giá trị delegable true/false —
     * không còn fallback cột delegable. Tham số delegable giữ lại cho
     * tương thích chữ ký, không tham gia quyết định. PROTECTED/
     * SERVICE_ONLY/SYSTEM_ONLY không bao giờ redelegate được.
     */
    public boolean isRedelegable(String grantClassification, Boolean delegable,
            PermissionScope permissionScope) {
        if (!isClassifiedBusinessScope(permissionScope)) return false;
        return REDELEGABLE.equals(grantClassification);
    }

    /** Actor hiện tại có cấp mới được permission này không (chưa xét scope Role đích).
     *  Chỉ classification quyết định; delegable không còn là căn cứ. */
    public boolean isGrantableForActor(String grantClassification, Boolean delegable,
            PermissionScope permissionScope, boolean verifiedOwner) {
        if (!isClassifiedBusinessScope(permissionScope)) return false;
        // REVIEW-05: classification null = chưa phân loại, không ai cấp
        // mới được — kể cả Owner, bất kể delegable true hay false. Không
        // fallback cột delegable; muốn cấp phải phân loại tường minh trước.
        return REDELEGABLE.equals(grantClassification)
                || (PROTECTED.equals(grantClassification) && verifiedOwner);
    }

    /**
     * Lý do permission không cấp mới được cho actor trong context hiện tại;
     * null khi cấp được. Cùng thứ tự ưu tiên với cổng ghi: trạng thái,
     * phân loại cấp quyền, rồi capability đã chọn của tổ chức sở hữu role.
     * Mã ổn định để FE dịch, không phải thông điệp hiển thị trực tiếp.
     */
    public String grantDisabledReason(String grantClassification, PermissionScope permissionScope,
            boolean active, boolean verifiedOwner, String requiredCapability,
            boolean capabilitySelected) {
        if (!active) return "PERMISSION_INACTIVE";
        if (!isClassifiedBusinessScope(permissionScope)) return "PERMISSION_SYSTEM_ONLY";
        if (grantClassification == null || grantClassification.isBlank()) {
            return "PERMISSION_NOT_CLASSIFIED";
        }
        if (SYSTEM_ONLY.equals(grantClassification)) return "PERMISSION_SYSTEM_ONLY";
        if (SERVICE_ONLY.equals(grantClassification)) return "PERMISSION_SERVICE_ONLY";
        if (PROTECTED.equals(grantClassification) && !verifiedOwner) {
            return "PERMISSION_PROTECTED_OWNER_ONLY";
        }
        if (!REDELEGABLE.equals(grantClassification) && !PROTECTED.equals(grantClassification)) {
            return "PERMISSION_NOT_CLASSIFIED";
        }
        if (requiredCapability != null && !capabilitySelected) {
            return "CAPABILITY_NOT_SELECTED:" + requiredCapability;
        }
        return null;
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
     * Overload không có grant_classification: luôn fail-closed (REVIEW-05).
     * Cột delegable đơn thuần không đủ căn cứ cấp mới cho bất kỳ actor nào,
     * kể cả Owner; caller phải dùng overload có classification tường minh.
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
     * SYSTEM_ONLY và null (chưa phân loại) không ai cấp mới được cho Role
     * nghiệp vụ, bất kể delegable true/false và kể cả Owner. Assignment
     * hiện hữu không đổi khi cập nhật Role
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
