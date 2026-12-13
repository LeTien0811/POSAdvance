package com.posadvance.platform.membership.internal.service.role;

import com.posadvance.platform.authorization.api.dto.audit.RoleAuditResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.api.dto.memberRole.MembershipRoleResponse;
import com.posadvance.platform.membership.api.memberRole.MemberRoleQueryApi;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberRoleQueryApiImpl implements MemberRoleQueryApi {
    private final CurrentActorContextProvider actors;
    private final MemberWorkingContextRepository workings;
    private final WorkspaceAccessApi workspaces;
    private final BusinessRoleQueryApi roles;

    private BusinessException denied() {
        return new BusinessException("MEMBER_ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    MemberWorkingContext findVisibleWork(CurrentActorContext actor, String memberId) {
        if (actor == null || memberId == null || memberId.isBlank()) throw denied();
        var current = workings.findByMemberIdAndWorkingStatusIn(memberId, List.of("PENDING", "WORKING"));
        if (current.size() != 1) throw denied();
        var work = current.getFirst();
        switch (work.getWorkingScope()) {
            case "GROUP" -> {
                if (!"GROUP".equals(actor.membershipScope()) || !work.getWorkingSpaceId().equals(actor.groupId())) throw denied();
            }
            case "MERCHANT" -> workspaces.requireMerchant(actor, work.getWorkingSpaceId(), true);
            case "STORE" -> {
                if (!workspaces.canViewStore(actor, work.getWorkingSpaceId())) throw denied();
            }
            default -> throw denied();
        }
        return work;
    }

    @Override
    public List<BusinessRolesResponse> getRolesForActor(CurrentActorContext actor) {
        if (actor == null || !actor.equals(actors.current())) throw denied();
        return roles.findOwnActiveRole().map(List::of).orElseGet(List::of);
    }

    @Override
    @RequirePermission(action = "ROLE_DIRECTORY", resourceType = "ROLE")
    public List<MembershipRoleResponse> assignments(String targetMembershipId) {
        var work = findVisibleWork(actors.current(), targetMembershipId);
        if (!roles.isActiveInCurrentWorkspace(work.getRoleId())) return List.of();
        var created = work.getCreatedAt() == null ? null : LocalDateTime.ofInstant(work.getCreatedAt(), ZoneOffset.UTC);
        return List.of(new MembershipRoleResponse(work.getMemberId(), work.getRoleId(), "ACTIVE",
                work.getCreatedBy(), created, null, null));
    }

    @Override
    public Page<RoleAuditResponse> history(String targetMembershipId, Pageable pageable) {
        var actor = actors.current();
        if (!actor.membershipId().equals(targetMembershipId)) findVisibleWork(actor, targetMembershipId);
        return roles.historyForMember(targetMembershipId, pageable);
    }
}
