package com.posadvance.platform.membership.api.memberRole;

import com.posadvance.platform.authorization.api.dto.audit.RoleAuditResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.membership.api.dto.memberRole.MembershipRoleResponse;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface MemberRoleQueryApi {
    List<BusinessRolesResponse> getRolesForActor(CurrentActorContext actor);

    List<MembershipRoleResponse> assignments(String targetMembershipId);

    Page<RoleAuditResponse> history(String targetMembershipId, Pageable pageable);
}
