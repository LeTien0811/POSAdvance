package com.posadvance.platform.membership.internal.service.role;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.dto.memberRole.ReplaceMembershipRolesRequest;
import com.posadvance.platform.membership.api.memberRole.MemberRoleWriteApi;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class MemberRoleWriteApiImpl implements MemberRoleWriteApi {
    private final CurrentActorContextProvider actors;
    private final MemberRoleQueryApiImpl queries;
    private final MemberWorkingWriteApi writer;

    private String requestedRole(ReplaceMembershipRolesRequest request) {
        if (request == null || request.getRoleIds() == null || request.getRoleIds().size() != 1) {
            throw new BusinessException("ONE_ROLE_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String role = request.getRoleIds().iterator().next();
        if (role == null || role.isBlank()) throw new BusinessException("ROLE_REQUIRED", HttpStatus.BAD_REQUEST);
        return role.trim();
    }

    @Override
    @Transactional
    public void replaceStaffRoles(String target, String merchantId, String assignedBy, ReplaceMembershipRolesRequest request) {
        CurrentActorContext actor = actors.current();
        if (!Objects.equals(merchantId, actor.merchantId()) || !Objects.equals(assignedBy, actor.membershipId())) throw denied();
        String role = requestedRole(request);
        var work = queries.findVisibleWork(actor, target);
        if (request.getStoreId() != null && (!"STORE".equals(work.getWorkingScope())
                || !request.getStoreId().equals(work.getWorkingSpaceId()))) throw denied();
        writer.updateRole(work.getWorkingId(), role, "ROLE_REPLACEMENT");
    }

    @Override
    public void addStaffRoles(String target, ReplaceMembershipRolesRequest request) {
        requestedRole(request);
        queries.findVisibleWork(actors.current(), target);
        throw new BusinessException("ACTIVE_ROLE_ALREADY_EXISTS", HttpStatus.CONFLICT);
    }

    @Override
    public void revoke(String target, String roleId) {
        validateRevocation(target, roleId, null);
    }

    @Override
    public void revokeStoreRole(String storeId, String target, String roleId) {
        if (storeId == null || storeId.isBlank()) throw denied();
        validateRevocation(target, roleId, storeId);
    }

    private void validateRevocation(String target, String roleId, String storeId) {
        var work = queries.findVisibleWork(actors.current(), target);
        if (storeId != null && (!"STORE".equals(work.getWorkingScope()) || !storeId.equals(work.getWorkingSpaceId()))) throw denied();
        if (!Objects.equals(roleId, work.getRoleId())) throw new BusinessException("ACTIVE_ROLE_NOT_FOUND", HttpStatus.CONFLICT);
        throw new BusinessException("ROLE_REPLACEMENT_REQUIRED", HttpStatus.CONFLICT);
    }

    private BusinessException denied() {
        return new BusinessException("MEMBER_ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
