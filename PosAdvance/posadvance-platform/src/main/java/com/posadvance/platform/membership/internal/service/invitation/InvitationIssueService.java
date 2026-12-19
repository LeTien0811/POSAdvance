package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.api.role.RoleAuditWriteApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.invitation.InvitationIdentityRules;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStaffInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStoreInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.StaffInvitationResponse;
import com.posadvance.platform.membership.internal.entity.StaffInvitation;
import com.posadvance.platform.membership.internal.entity.StoreInvitation;
import com.posadvance.platform.membership.internal.enums.InvitationStatus;
import com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.workflow.api.ApprovalApi;
import com.posadvance.platform.workflow.api.RequiresApproval;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InvitationIssueService {
    private final CurrentActorContextProvider actors;
    private final StaffInvitationRepository staffInvitations;
    private final StoreInvitationRepository storeInvitations;
    private final BusinessRoleQueryApi roles;
    private final MerchantQueryApi merchants;
    private final MerchantStoreAssignmentApi bindings;
    private final InvitationTokens tokens;
    private final ApprovalApi approvals;
    private final RoleAuditWriteApi audit;
    private final InvitationDraftRecords drafts;
    private final InvitationRecipientEligibilityPolicy eligibility;

    private void requireTokenKey() {
        if (!tokens.configured())
            throw new BusinessException("INVITATION_TOKEN_KEY_NOT_CONFIGURED", HttpStatus.SERVICE_UNAVAILABLE);
    }

    private Map<String, Long> roleVersion(CurrentActorContext actor, String roleId, String scope,
            String targetSpaceId) {
        var role = roles.inspectInvitationRole(actor, roleId, scope, targetSpaceId);
        return Map.of(role.roleId(), role.version());
    }

    @Transactional
    @RequiresApproval(type = "MERCHANT_INVITATION", requestPermission = "MEMBERSHIP_INVITATION", approvalPermission = "MEMBERSHIP_REQUEST_APPROVAL")
    public StaffInvitationResponse createStaff(CreateStaffInvitationRequest request) {
        approvals.requireCurrentCommand("MERCHANT_INVITATION");
        requireTokenKey();
        CurrentActorContext actor = actors.current();
        drafts.validate(actor, request.draftId(), request.draftVersion(), null,
                InvitationDraftRecords.content(request), true);
        String email = InvitationIdentityRules.normalizedEmail(request.email());
        eligibility.requireEligibleByEmail(email, actor.subject());
        Instant now = Instant.now();
        var previous = staffInvitations.findByMerchantIdAndEmailIgnoreCaseAndStatus(actor.merchantId(), email,
                InvitationStatus.PENDING);
        if (previous.isPresent()) {
            var old = staffInvitations.lockById(previous.get().getInvitationId()).orElseThrow();
            if (old.getExpiresAt() == null || old.getExpiresAt().isAfter(now)) {
                throw new BusinessException("INVITATION_ALREADY_PENDING", HttpStatus.CONFLICT);
            }
            old.setStatus(InvitationStatus.EXPIRED);
            old.setUpdatedAt(now);
            staffInvitations.saveAndFlush(old);
        }
        String id = UUID.randomUUID().toString();
        String generation = UUID.randomUUID().toString();
        var receipt = approvals.currentExecution();
        Map<String, Long> roleVersions = roleVersion(actor, request.resolvedRoleIds().iterator().next(),
                request.membershipScope(), actor.merchantId());
        StaffInvitation invitation = StaffInvitation.builder().invitationId(id).merchantId(actor.merchantId())
                .issuerSubject(actor.subject()).invitedBy(actor.membershipId())
                .invitedByDomain(actor.membershipDomain().name()).email(email).firstName(request.firstName().trim())
                .lastName(request.lastName().trim()).phone(request.phone()).roleVersions(roleVersions)
                .storeIds(request.storeIds().stream().sorted().toList()).membershipScope(request.membershipScope())
                .workingStart(request.workingStart()).workingEnd(request.workingEnd()).workingTimeZone(request.timeZoneId())
                .status(InvitationStatus.PENDING).generation(generation).lastSentAt(now)
                .tokenHash(tokens.hash(tokens.deliveryToken(id, generation))).expiresAt(now.plus(Duration.ofDays(7)))
                .approvalRequestId(receipt.requestId()).approvedProposalHash(receipt.proposalHash())
                .deliveryChannel("GENERIC").deliveryStatus("QUEUED").deliveryNextAttemptAt(now).build();
        staffInvitations.saveAndFlush(invitation);
        drafts.markSent(request.draftId(), id);
        approvals.bindCurrentResource(id);
        audit.recordInvitationManagerChange(actor.merchantId(), id, "CREATE_INVITATION");
        String merchantName = merchants.findById(actor.merchantId()).orElseThrow().displayName();
        return new StaffInvitationResponse(id, actor.merchantId(), merchantName, email, invitation.getFirstName(),
                invitation.getLastName(), invitation.getPhone(), roleVersions, invitation.getStoreIds(),
                invitation.getStatus().name(), invitation.getExpiresAt(), actor.membershipId(), null,
                invitation.getDeliveryStatus(), invitation.getDeliveryAttempts(), invitation.getDeliveryErrorCode(),
                invitation.getCreatedAt(), invitation.getVersion(), true, true, invitation.getWorkingStart(),
                invitation.getWorkingEnd(), invitation.getWorkingTimeZone());
    }

    @Transactional
    @RequiresApproval(type = "STORE_INVITATION", requestPermission = "MEMBERSHIP_INVITATION", approvalPermission = "MEMBERSHIP_REQUEST_APPROVAL", storeArgument = 0)
    public InvitationReadService.StoreInvitationResponse createStore(String storeId,
            CreateStoreInvitationRequest request) {
        approvals.requireCurrentCommand("STORE_INVITATION");
        requireTokenKey();
        CurrentActorContext actor = actors.current();
        drafts.validate(actor, request.draftId(), request.draftVersion(), storeId,
                InvitationDraftRecords.content(request), true);
        var binding = bindings.lockActiveBinding(actor.merchantId(), storeId);
        String email = InvitationIdentityRules.normalizedEmail(request.email());
        eligibility.requireEligibleByEmail(email, actor.subject());
        Instant now = Instant.now();
        if (storeInvitations.existsByStoreIdAndEmailIgnoreCaseAndStatusAndExpiresAtAfter(storeId, email, "PENDING",
                now))
            throw new BusinessException("INVITATION_ALREADY_PENDING", HttpStatus.CONFLICT);
        String generation = UUID.randomUUID().toString();
        var receipt = approvals.currentExecution();
        StoreInvitation invitation = StoreInvitation.builder().storeId(storeId).bindingId(binding.assignmentId())
                .bindingVersion(binding.version()).invitedBy(actor.membershipId())
                .invitedByDomain(actor.membershipDomain().name()).issuerUserId(actor.subject()).email(email)
                .firstName(request.firstName().trim()).lastName(request.lastName().trim())
                .workingStart(request.workingStart()).workingEnd(request.workingEnd()).workingTimeZone(request.timeZoneId())
                .phone(request.phone())
                .roleProposal(roleVersion(actor, request.resolvedRoleIds().iterator().next(), "STORE", storeId))
                .status("PENDING").generation(generation).lastSentAt(now)
                .expiresAt(now.plus(Duration.ofDays(7)))
                .approvalRequestId(receipt.requestId()).proposalHash(receipt.proposalHash()).build();
        invitation = storeInvitations.saveAndFlush(invitation);
        String id = invitation.getInvitationId();
        invitation.setTokenHash(tokens.hash(tokens.deliveryToken(id, generation)));
        storeInvitations.saveAndFlush(invitation);
        drafts.markSent(request.draftId(), id);
        approvals.bindCurrentResource(id);
        audit.recordInvitationManagerChange(actor.merchantId(), id, "CREATE_INVITATION");
        return new InvitationReadService.StoreInvitationResponse(id, storeId, actor.merchantId(), "PENDING",
                invitation.getExpiresAt(), null, invitation.getVersion(), true, true, invitation.getWorkingStart(),
                invitation.getWorkingEnd(), invitation.getWorkingTimeZone(), invitation.getPhone(),
                invitation.getEmail(), invitation.getFirstName(), invitation.getLastName());
    }
}
