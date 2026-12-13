package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.internal.persistence.entity.SystemMembershipEntity;
import com.posadvance.platform.admin.internal.persistence.repository.SystemMembershipRepository;
import com.posadvance.platform.admin.api.AdminPorts.AuthorizationPort;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import org.springframework.stereotype.Component;
import java.util.UUID;

/** Selector headers are UNTRUSTED; verify membership ownership and ACTIVE before Authorization API. */
@Component
public class SystemAccessGuard implements com.posadvance.platform.admin.api.SystemGroupAuthorityApi {
    private final ActorIdentity actorIdentity;
    private final SystemMembershipRepository repository;
    private final AuthorizationPort authorization;
    public SystemAccessGuard(ActorIdentity actorIdentity,SystemMembershipRepository repository,AuthorizationPort authorization){
        this.actorIdentity=actorIdentity;this.repository=repository;this.authorization=authorization;
    }
    public record SystemActor(String keycloakUserId,UUID membershipId) {}
    public SystemActor requireActor(String scope, UUID selectedMembershipId) {
        if (!"SYSTEM".equals(scope) || selectedMembershipId == null) throw ApiProblem.denied();
        String userId=actorIdentity.userId();
        SystemMembershipEntity membership=repository.findById(selectedMembershipId).orElseThrow(ApiProblem::denied);
        if (!userId.equals(membership.getKeycloakUserId()) || !"ACTIVE".equals(membership.getStatus())) throw ApiProblem.denied();
        return new SystemActor(userId,selectedMembershipId);
    }
    public SystemActor require(String scope,UUID selectedMembershipId,String permission,String resource,String target) {
        SystemActor actor=requireActor(scope,selectedMembershipId);
        authorization.requireSystemPermission(actor.keycloakUserId(),actor.membershipId(),permission,resource,target);
        return actor;
    }
    /**
     * Chỉ actor SYSTEM đã xác minh và có ít nhất một trong các permission hệ
     * thống nêu tên (qua AuthorizationPort chính thức) mới qua được; thiếu
     * permission hoặc Authorization không khả dụng đều fail-closed.
     */
    public SystemActor requireAny(String scope,UUID selectedMembershipId,java.util.Collection<String> permissions,
            String resource,String target) {
        SystemActor actor=requireActor(scope,selectedMembershipId);
        java.util.List<String> granted=authorization.effectiveSystemPermissions(actor.keycloakUserId(),actor.membershipId());
        if (granted==null || permissions==null || permissions.stream().noneMatch(granted::contains)) throw ApiProblem.denied();
        return actor;
    }
    public void requireActorPermission(SystemActor actor,String permission,String resource,String target) {
        authorization.requireSystemPermission(actor.keycloakUserId(),actor.membershipId(),permission,resource,target);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public String requireGroupAuthority(UUID membershipId, String permission, String groupId) {
        if (membershipId == null || groupId == null || groupId.isBlank()
                || !(STATUS.equals(permission) || SALES_READ.equals(permission))) throw ApiProblem.denied();
        String user = actorIdentity.userId();
        var member = repository.lockForGroupAuthority(membershipId).orElseThrow(ApiProblem::denied);
        // DEC-01/02 grant these two Group operations to authoritative System Managers.
        if (!user.equals(member.getKeycloakUserId()) || !"ACTIVE".equals(member.getStatus())
                || !"SYSTEM_MANAGER".equals(member.getMembershipType())) throw ApiProblem.denied();
        return membershipId.toString();
    }
}
