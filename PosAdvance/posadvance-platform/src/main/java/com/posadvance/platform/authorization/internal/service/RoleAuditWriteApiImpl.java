package com.posadvance.platform.authorization.internal.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.RoleAuditWriteApi;
import com.posadvance.platform.authorization.internal.entity.RoleChangeAudit;
import com.posadvance.platform.authorization.internal.repository.audit.RoleAuditRepository;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import java.time.Instant;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RoleAuditWriteApiImpl implements RoleAuditWriteApi {
    private final RoleAuditRepository audits;
    private final CurrentActorContextProvider actors;
    private final ObjectMapper mapper;

    // Audit kèm WorkingContext của actor để truy vết đúng không gian
    // thao tác, không chỉ merchantId.
    private java.util.Map<String, Object> actorContext() {
        var actor = actors.current();
        var context = new java.util.LinkedHashMap<String, Object>();
        if (actor != null) {
            context.put("contextType", actor.membershipScope());
            context.put("contextId", switch (actor.membershipScope() == null ? "" : actor.membershipScope()) {
                case "GROUP" -> actor.groupId();
                case "STORE" -> actor.storeId();
                default -> actor.merchantId();
            });
            context.put("groupId", actor.groupId());
            context.put("merchantId", actor.merchantId());
            context.put("storeId", actor.storeId());
        }
        return context;
    }

    private String roleState(String roleId) {
        try {
            var state = actorContext();
            if (roleId != null) state.put("roleId", roleId);
            return mapper.writeValueAsString(state);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("ROLE_AUDIT_SERIALIZATION_FAILED", ex);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordMemberRoleChange(String targetMembershipId, String roleId, String action,
            String beforeRoleId, String afterRoleId) {
        var actor = actors.current();
        RoleChangeAudit audit = RoleChangeAudit.builder()
                .merchantId(actor.merchantId()).groupId(actor.groupId()).actorMembershipId(actor.membershipId())
                .actorIdentityId(actor.subject()).actorKind("MEMBERSHIP")
                .targetMembershipId(targetMembershipId).roleId(roleId).action(action)
                .beforeState(roleState(beforeRoleId)).afterState(roleState(afterRoleId))
                .correlationId(java.util.UUID.randomUUID().toString())
                .createdAt(Instant.now()).build();
        audits.save(audit);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordWorkTermination(String targetMembershipId, String assignmentId) {
        var actor = actors.current();
        try {
            var stateMap = actorContext();
            stateMap.put("assignmentId", assignmentId);
            stateMap.put("status", "TERMINATED");
            String state = mapper.writeValueAsString(stateMap);
            audits.save(RoleChangeAudit.builder().merchantId(actor.merchantId()).groupId(actor.groupId()).actorMembershipId(actor.membershipId())
                    .actorIdentityId(actor.subject()).actorKind("MEMBERSHIP").targetMembershipId(targetMembershipId)
                    .action("MERCHANT_ASSIGNMENT_TERMINATION").beforeState("{}").afterState(state)
                    .correlationId(java.util.UUID.randomUUID().toString()).createdAt(Instant.now()).build());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("ROLE_AUDIT_SERIALIZATION_FAILED", ex);
        }
    }

    private String invitationState(String invitationId, String merchantId) {
        try {
            var state = actorContext();
            if (state.isEmpty()) {
                state.put("contextType", "MERCHANT");
                state.put("contextId", merchantId);
                state.put("merchantId", merchantId);
            }
            state.put("invitationId", invitationId);
            return mapper.writeValueAsString(state);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("ROLE_AUDIT_SERIALIZATION_FAILED", ex);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInvitationRecipientChange(String merchantId, String invitationId, String action, String membershipId) {
        com.posadvance.platform.common.security.SecurityUtils.requireVerifiedEmail();
        String subject = com.posadvance.platform.common.security.SecurityUtils.requireAuthenticatedJwt().getSubject();
        audits.save(RoleChangeAudit.builder().merchantId(merchantId).actorIdentityId(subject).actorKind("IDENTITY")

                .targetMembershipId(membershipId).action(action).beforeState("{}").afterState(invitationState(invitationId, merchantId))
                .correlationId(java.util.UUID.randomUUID().toString()).createdAt(Instant.now()).build());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordInvitationManagerChange(String merchantId, String invitationId, String action) {
        var actor = actors.current();
        if (actor == null || !java.util.Objects.equals(merchantId, actor.merchantId()))
            throw new IllegalStateException("INVITATION_AUDIT_ACTOR_INVALID");
        audits.save(RoleChangeAudit.builder().merchantId(merchantId).groupId(actor.groupId())
                .actorMembershipId(actor.membershipId())
                .actorIdentityId(actor.subject()).actorKind("MEMBERSHIP").action(action).beforeState("{}")
                .afterState(invitationState(invitationId, merchantId)).correlationId(java.util.UUID.randomUUID().toString())
                .createdAt(Instant.now()).build());
    }
}
