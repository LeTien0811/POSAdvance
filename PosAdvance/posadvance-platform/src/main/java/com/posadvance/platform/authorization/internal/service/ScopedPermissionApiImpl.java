package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Chỉ đánh giá dữ liệu actor; caller phải tự chứng minh có quyền sử dụng actor trong luồng của mình. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class ScopedPermissionApiImpl implements ScopedPermissionApi {
    private final MemberContextApi memberContext;
    private final PermissionQueryApi permissions;
    private final BusinessRoleRepository roles;
    private final OrganizationBranchApi branches;
    private final RbacPolicy policy;

    @Override
    public boolean allowed(CurrentActorContext actor, String permissionCode) {
        if (actor == null || permissionCode == null || permissionCode.isBlank()) return false;
        try {
            CurrentActorContext current = memberContext.resolveWorkflowMember(actor);
            var working = memberContext.findWorkflowWorking(current);
            var role = memberContext.findWorkflowActiveRoleId(current);
            if (working.isEmpty() || role.isEmpty() || !role.get().equals(working.get().roleId())) return false;
            var roleData = roles.findById(role.get()).orElse(null);
            if (roleData == null || !"ACTIVE".equals(roleData.getStatus())) return false;
            String groupId;
            if ("GROUP".equals(current.membershipScope())) {
                groupId = current.groupId();
            } else {
                var branch = branches.findActiveMerchantBranch(current.merchantId());
                if (branch.isEmpty()) return false;
                groupId = branch.get().groupId();
            }
            if (!policy.validRoleOwner(roleData.isInitialRole(), roleData.getOwnerScope(), roleData.getOwnerId(),
                    current.merchantId(), groupId)) return false;
            for (var permission : permissions.findWorkflowActivePermissions(current)) {
                if (permissionCode.equals(permission.getCode())) return true;
            }
            return false;
        } catch (BusinessException ex) {
            return false;
        }
    }
}
