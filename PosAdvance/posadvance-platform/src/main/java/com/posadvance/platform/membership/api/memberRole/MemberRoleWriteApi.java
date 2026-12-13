package com.posadvance.platform.membership.api.memberRole;

import com.posadvance.platform.membership.api.dto.memberRole.ReplaceMembershipRolesRequest;

public interface MemberRoleWriteApi {
    void replaceStaffRoles(String target, String merchantId, String assignedBy, ReplaceMembershipRolesRequest request);

    void addStaffRoles(String target, ReplaceMembershipRolesRequest request);

    void revoke(String target, String roleId);

    void revokeStoreRole(String storeId, String target, String roleId);
}
