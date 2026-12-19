package com.posadvance.platform.membership.internal.service.invitation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStaffInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStoreInvitationRequest;
import com.posadvance.platform.membership.internal.entity.StaffInvitation;
import com.posadvance.platform.membership.internal.entity.StoreInvitation;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.workflow.api.ApprovalApi;
import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InvitationApprovalVerifier {
    private final ApprovalApi approvals;
    private final MemberContextApi members;
    private final BusinessRoleQueryApi roles;
    private final ScopedPermissionApi permissions;
    private final MerchantStoreAssignmentApi bindings;
    private final MerchantQueryApi merchants;
    private final StoreQueryApi stores;
    private final ObjectMapper mapper;
    private final GroupInvitationRecords groupInvitations;

    private final com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository staff;
    private final com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository storeInvitations;
    private final com.posadvance.platform.membership.api.invitation.InvitationTokens tokens;
    private final com.posadvance.platform.common.spi.NativeIdentityFenceApi identityFence;

    public record AcceptedTerms(CurrentActorContext issuer, String subject, String scope, String spaceId,
            String roleId, java.time.LocalDate start, java.time.LocalDate end, String zone) {
    }

    public AcceptedTerms requireAcceptance(
            com.posadvance.platform.membership.api.working.JoinWorkingRequest request) {
        if (request.invitationId() == null || request.invitationDomain() == null) throw changed();
        // Lifecycle đã kiểm tra Keycloak live trước đó. Dùng lại identity đã xác thực của request
        // khi khóa DB đang được giữ, tránh gọi provider lần thứ hai.
        com.posadvance.platform.common.security.SecurityUtils.requireVerifiedEmail();
        var jwt = com.posadvance.platform.common.security.SecurityUtils.requireAuthenticatedJwt();
        var recipient = new com.posadvance.platform.common.context.AuthenticatedIdentity(
                jwt.getSubject(), jwt.getClaimAsString("email"), true);
        identityFence.requireHeld(recipient.userId());
        if (request.invitationDomain() == com.posadvance.platform.common.context.MembershipDomain.GROUP) {
            var invitation = groupInvitations.read(request.invitationId(), true);
            approvals.requireInvitationExecution(GroupInvitationRecords.COMMAND, invitation.groupId(),
                    invitation.id(), invitation.issuerId());
            groupInvitations.pending(invitation);
            groupInvitations.recipient(invitation, request.token(), recipient);
            return new AcceptedTerms(groupInvitations.issuer(invitation), recipient.userId(), "GROUP",
                    invitation.groupId(), invitation.roleId(), invitation.start(), invitation.end(), invitation.zone());
        }
        if (request.invitationDomain() == com.posadvance.platform.common.context.MembershipDomain.MERCHANT) {
            var invitation = staff.lockById(request.invitationId()).orElseThrow(this::changed);
            approvals.requireInvitationExecution("MERCHANT_INVITATION", invitation.getMerchantId(),
                    request.invitationId(), invitation.getInvitedBy());
            requireRecipient(request.token(), invitation.getEmail(), invitation.getTokenHash(),
                    invitation.getStatus().name(), invitation.getExpiresAt(), recipient);
            var issuer = verify(invitation);
            String scope = invitation.getMembershipScope();
            String space = "STORE".equals(scope) ? invitation.getStoreIds().getFirst() : invitation.getMerchantId();
            return new AcceptedTerms(issuer, recipient.userId(), scope, space, soleRole(invitation.getRoleVersions()),
                    invitation.getWorkingStart(), invitation.getWorkingEnd(), invitation.getWorkingTimeZone());
        }
        if (request.invitationDomain() != com.posadvance.platform.common.context.MembershipDomain.STORE) throw changed();
        var invitation = storeInvitations.lockById(request.invitationId()).orElseThrow(this::changed);
        var binding = bindings.findActiveAssignmentByStoreId(invitation.getStoreId()).orElseThrow(this::changed);
        approvals.requireInvitationExecution("STORE_INVITATION", binding.merchantId(),
                request.invitationId(), invitation.getInvitedBy());
        requireRecipient(request.token(), invitation.getEmail(), invitation.getTokenHash(),
                invitation.getStatus(), invitation.getExpiresAt(), recipient);
        return new AcceptedTerms(verify(invitation, binding.merchantId()), recipient.userId(), "STORE",
                invitation.getStoreId(), soleRole(invitation.getRoleProposal()), invitation.getWorkingStart(),
                invitation.getWorkingEnd(), invitation.getWorkingTimeZone());
    }

    private void requireRecipient(String token, String email, String tokenHash, String status, java.time.Instant expiresAt,
            com.posadvance.platform.common.context.AuthenticatedIdentity recipient) {
        if (!"PENDING".equals(status) || expiresAt == null || !expiresAt.isAfter(java.time.Instant.now())
                || !recipient.emailVerified() || !normalizeEmail(email).equals(normalizeEmail(recipient.email()))
                || !tokens.matches(token, tokenHash)) throw changed();
    }

    private BusinessException changed() {
        return new BusinessException("INVITATION_APPROVAL_OR_ROLE_CHANGED", HttpStatus.CONFLICT);
    }

    private JsonNode json(String value) {
        try {
            JsonNode result = mapper.readTree(value);
            if (result == null)
                throw changed();
            return result;
        } catch (IOException | IllegalArgumentException ex) {
            throw changed();
        }
    }

    private <T> T convert(JsonNode value, Class<T> type) {
        try {
            T result = mapper.treeToValue(value, type);
            if (result == null)
                throw changed();
            return result;
        } catch (IOException | IllegalArgumentException ex) {
            throw changed();
        }
    }

    private CurrentActorContext validateRole(ApprovalApi.InvitationProof proof, String roleId, Long version,
            String scope, String targetSpaceId) {
        JsonNode evidence = json(proof.sourceEvidence());
        CurrentActorContext actor = proof.requester();
        com.posadvance.platform.authorization.api.dto.role.InvitationRoleSnapshot snapshot;
        try {
            // Đường chặt khi issuer còn ở đúng vị trí: còn quyền mời + gán
            // role và role còn gán được cho đúng tổ chức đích.
            CurrentActorContext current = members.resolveWorkflowMember(proof.requester());
            if (!permissions.allowed(current, "MEMBERSHIP_INVITATION")
                    || !permissions.allowed(current, "ROLE_ASSIGN"))
                throw changed();
            snapshot = roles.inspectInvitationRole(current, roleId, scope, targetSpaceId);
            actor = current;
        } catch (BusinessException issuerMoved) {
            // Lời mời đã được duyệt không chết oan chỉ vì issuer đổi vị trí:
            // xét lại chặt theo tổ chức đích (binding, role ACTIVE/version/
            // fingerprint, Phương án A, trần grant, capability) với cờ Owner
            // đã đóng băng trong bằng chứng phê duyệt. Bằng chứng cũ thiếu cờ
            // thì coi như không phải Owner (fail-closed với PROTECTED).
            boolean frozenOwner = Boolean.parseBoolean(evidence.path("invitationVerifiedOwner").asText("false"));
            try {
                snapshot = roles.inspectInvitationRoleForTarget(roleId, scope, targetSpaceId, frozenOwner);
            } catch (BusinessException targetInvalid) {
                throw changed();
            }
        }
        if (version == null || !version.equals(snapshot.version())
                || !version.toString().equals(evidence.path("role:" + roleId).asText())
                || !snapshot.permissionFingerprint().equals(evidence.path("rolePermissions:" + roleId).asText()))
            throw changed();
        return actor;
    }

    private String soleRole(Map<String, Long> roleVersions) {
        if (roleVersions == null || roleVersions.size() != 1)
            throw changed();
        String roleId = roleVersions.keySet().iterator().next();
        if (roleId == null || roleId.isBlank())
            throw changed();
        return roleId;
    }

    private void validateStore(String merchantId, String storeId, JsonNode evidence) {
        var binding = bindings.findActiveAssignmentByStoreId(storeId)
                .filter(b -> merchantId.equals(b.merchantId())).orElseThrow(this::changed);
        stores.findStoreById(storeId).filter(s -> s.status() == StoreStatus.ACTIVE)
                .orElseThrow(this::changed);
        // Chỉ đóng băng bindingId:bindingVersion + múi giờ + ACTIVE; sửa
        // metadata Store (tăng Store.version) không làm lời mời stale.
        String frozenTimeZone = evidence.path("timeZone:" + storeId).asText(null);
        String currentTimeZone = stores.findStoreTimeZone(storeId).orElseThrow(this::changed);
        if (!(binding.assignmentId() + ":" + binding.version())
                        .equals(evidence.path("binding:" + storeId).asText())
                || (frozenTimeZone != null && !frozenTimeZone.equals(currentTimeZone)))
            throw changed();
    }

    CurrentActorContext verify(StaffInvitation invitation) {
        var proof = approvals.invitationProof(invitation.getApprovalRequestId(), invitation.getMerchantId(),
                invitation.getInvitedBy(), invitation.getInvitationId(), invitation.getApprovedProposalHash());
        if (!"MERCHANT_INVITATION".equals(proof.commandType())
                || !Objects.equals(invitation.getIssuerSubject(), proof.requester().subject()))
            throw changed();
        JsonNode args = json(proof.proposal());
        if (!args.isArray() || args.size() != 1)
            throw changed();
        var request = convert(args.get(0), CreateStaffInvitationRequest.class);
        String roleId = soleRole(invitation.getRoleVersions());
        if (!request.resolvedRoleIds().equals(Set.of(roleId))
                || !Objects.equals(request.membershipScope(), invitation.getMembershipScope())
                || !Objects.equals(normalizeEmail(request.email()), normalizeEmail(invitation.getEmail()))
                || !Objects.equals(normalizeName(request.firstName()), invitation.getFirstName())
                || !Objects.equals(normalizeName(request.lastName()), invitation.getLastName())
                || !Objects.equals(request.phone(), invitation.getPhone())
                || request.workingStart() == null || request.timeZoneId() == null
                || !Objects.equals(request.workingStart(), invitation.getWorkingStart())
                || !Objects.equals(request.workingEnd(), invitation.getWorkingEnd())
                || !Objects.equals(request.timeZoneId(), invitation.getWorkingTimeZone())
                || request.storeIds() == null || invitation.getStoreIds() == null
                || !request.storeIds().equals(new HashSet<>(invitation.getStoreIds())))
            throw changed();
        JsonNode evidence = json(proof.sourceEvidence());
        for (String storeId : request.storeIds())
            validateStore(invitation.getMerchantId(), storeId, evidence);
        String zone;
        if ("STORE".equals(request.membershipScope())) {
            if (request.storeIds().size() != 1) throw changed();
            zone = stores.findStoreTimeZone(request.storeIds().iterator().next()).orElseThrow(this::changed);
        } else if ("MERCHANT".equals(request.membershipScope())) {
            zone = merchants.findMerchantTimeZone(invitation.getMerchantId()).orElseThrow(this::changed);
        } else {
            throw changed();
        }
        InvitationApprovalCommands.checkWorkingTerm(request.workingStart(), request.workingEnd(), request.timeZoneId(), zone);
        return validateRole(proof, roleId, invitation.getRoleVersions().get(roleId), invitation.getMembershipScope(),
                "STORE".equals(invitation.getMembershipScope())
                        ? invitation.getStoreIds().getFirst() : invitation.getMerchantId());
    }

    CurrentActorContext verify(StoreInvitation invitation, String merchantId) {
        var proof = approvals.invitationProof(invitation.getApprovalRequestId(), merchantId,
                invitation.getInvitedBy(), invitation.getInvitationId(), invitation.getProposalHash());
        if (!"STORE_INVITATION".equals(proof.commandType())
                || !Objects.equals(invitation.getIssuerUserId(), proof.requester().subject()))
            throw changed();
        JsonNode args = json(proof.proposal());
        if (!args.isArray() || args.size() != 2 || !invitation.getStoreId().equals(args.get(0).asText()))
            throw changed();
        var request = convert(args.get(1), CreateStoreInvitationRequest.class);
        String roleId = soleRole(invitation.getRoleProposal());
        if (!request.resolvedRoleIds().equals(Set.of(roleId))
                || !Objects.equals(normalizeEmail(request.email()), normalizeEmail(invitation.getEmail()))
                || !Objects.equals(normalizeName(request.firstName()), invitation.getFirstName())
                || !Objects.equals(normalizeName(request.lastName()), invitation.getLastName())
                || !Objects.equals(request.phone(), invitation.getPhone())
                || request.workingStart() == null || request.timeZoneId() == null
                || !Objects.equals(request.workingStart(), invitation.getWorkingStart())
                || !Objects.equals(request.workingEnd(), invitation.getWorkingEnd())
                || !Objects.equals(request.timeZoneId(), invitation.getWorkingTimeZone()))
            throw changed();
        var binding = bindings.findActiveAssignmentByStoreId(invitation.getStoreId()).orElseThrow(this::changed);
        if (!merchantId.equals(binding.merchantId())
                || !Objects.equals(invitation.getBindingId(), binding.assignmentId())
                || !Objects.equals(invitation.getBindingVersion(), binding.version()))
            throw changed();
        validateStore(merchantId, invitation.getStoreId(), json(proof.sourceEvidence()));
        String zone = stores.findStoreTimeZone(invitation.getStoreId()).orElseThrow(this::changed);
        InvitationApprovalCommands.checkWorkingTerm(request.workingStart(), request.workingEnd(), request.timeZoneId(), zone);
        return validateRole(proof, roleId, invitation.getRoleProposal().get(roleId), "STORE", invitation.getStoreId());
    }

    private String normalizeEmail(String email) {
        if (email == null)
            throw changed();
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private String normalizeName(String value) {
        if (value == null)
            throw changed();
        return value.trim();
    }
}
