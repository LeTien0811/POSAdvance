package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.authorization.api.role.RoleAuditWriteApi;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.common.spi.ScopedPermissionApi;

import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.internal.accountstatus.AccountStatusGuard;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.api.identity.NativeStoreIdentityApi;
import com.posadvance.platform.membership.api.working.JoinWorkingRequest;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.internal.dto.invitation.StaffInvitationResponse;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.entity.StaffInvitation;
import com.posadvance.platform.membership.internal.entity.StoreInvitation;
import com.posadvance.platform.membership.internal.enums.InvitationStatus;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.invitation.InvitationRecipientRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantOutboxApi;
import com.posadvance.platform.merchant.api.dto.CreateOutboxEventCommand;
import com.posadvance.platform.notification.api.NotificationApi;
import com.posadvance.platform.notification.api.NotificationApi.SourceKind;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.workflow.api.ApprovalApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InvitationLifecycleService {
    private final StaffInvitationRepository staff;
    private final StoreInvitationRepository storeInvitations;
    private final InvitationRecipientRepository recipients;
    private final MemberContextRepository members;
    private final MemberWorkingContextRepository workingContexts;
    private final MemberWriteApi memberWriter;
    private final MemberWorkingWriteApi workingWriter;
    private final NativeStoreIdentityApi nativeIdentity;
    private final MemberContextApi contexts;
    private final RoleAuditWriteApi audit;
    private final InvitationIdentityProvider identities;
    private final NativeIdentityFenceApi identityFence;
    private final AuthorizationFenceApi fences;
    private final ScopedPermissionApi permissions;
    private final CurrentActorContextProvider actors;
    private final MerchantQueryApi merchants;
    private final com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi branches;
    private final com.posadvance.platform.group.api.GroupQueryApi groups;
    private final MerchantStoreAssignmentApi bindings;
    private final MerchantOutboxApi identityOutbox;
    private final StoreQueryApi stores;
    private final InvitationTokens tokens;
    private final ApprovalApi approvals;
    private final InvitationApprovalVerifier verifier;
    private final InvitationDeliveryService delivery;
    private final NotificationApi notifications;
    private final InvitationReadService views;
    private final InvitationRecipientEligibilityPolicy eligibility;
    private final EntityManager entityManager;

    private BusinessException invalid() { return new BusinessException("INVITATION_INVALID", HttpStatus.FORBIDDEN); }
    private BusinessException conflict(String code) { return new BusinessException(code, HttpStatus.CONFLICT); }

    private void verifyRecipient(String email, String tokenHash, String token, AuthenticatedIdentity identity) {
        if (identity == null || !identity.emailVerified() || identity.email() == null || email == null
                || !identity.email().equalsIgnoreCase(email.trim()) || !tokens.matches(token, tokenHash)) throw invalid();
    }

    private void pending(String status, Instant expiresAt) {
        if (!"PENDING".equals(status) || expiresAt == null || !expiresAt.isAfter(Instant.now()))
            throw conflict("INVITATION_NOT_PENDING");
    }

    private StaffInvitation lockedStaff(String id) {
        StaffInvitation invitation = staff.lockById(id).orElseThrow(this::invalid);
        entityManager.refresh(invitation, LockModeType.PESSIMISTIC_WRITE);
        return invitation;
    }

    private StoreInvitation lockedStore(String id) {
        StoreInvitation invitation = storeInvitations.lockById(id).orElseThrow(this::invalid);
        entityManager.refresh(invitation, LockModeType.PESSIMISTIC_WRITE);
        return invitation;
    }

    private void requireSameRecipient(String memberId, AuthenticatedIdentity identity) {
        if (memberId == null || members.findBySubject(identity.userId())
                .filter(member -> memberId.equals(member.membershipId())).isEmpty()) throw invalid();
    }

    /**
     * Thứ tự khóa tổ chức toàn cục: Group, rồi Merchant, rồi Store theo ID
     * tăng dần, cuối cùng binding theo cùng thứ tự Store. Group cha tra từ
     * nhánh Merchant, không dựa actor.groupId() (actor STORE có groupId
     * null dù Merchant thuộc Group).
     */
    private void lockOrganization(String merchantId, List<String> storeIds, CurrentActorContext issuer) {
        var branch = branches.findActiveMerchantBranch(merchantId).orElseThrow(this::invalid);
        if (branch.groupId() != null && !"ACTIVE".equals(groups.lockById(branch.groupId()).status())) throw invalid();
        merchants.lockActiveMerchant(merchantId);
        var ordered = new java.util.TreeSet<>(storeIds);
        if (issuer != null && issuer.storeId() != null
                && merchantId.equals(issuer.merchantId())) ordered.add(issuer.storeId());
        for (String storeId : ordered) stores.lockActiveStore(storeId);
        for (String storeId : ordered) bindings.lockActiveBinding(merchantId, storeId);
    }

    /** Khóa Membership người nhận (nếu đã có) trước khi khóa lời mời. */
    private void lockRecipientMembership(AuthenticatedIdentity recipient) {
        members.findBySubject(recipient.userId()).ifPresent(member -> {
            var locked = members.lockMember(member.membershipId(), member.subject()).orElseThrow(this::invalid);
            entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
        });
    }

    void lockParticipants(CurrentActorContext issuer, AuthenticatedIdentity recipient) {
        List<Membership> people = new ArrayList<>();
        people.add(members.findById(issuer.membershipId()).orElseThrow(this::invalid));
        members.findBySubject(recipient.userId()).ifPresent(people::add);
        people.sort(Comparator.comparing(Membership::membershipId));
        String previous = null;
        for (Membership person : people) {
            if (person.membershipId().equals(previous)) continue;
            var locked = members.lockMember(person.membershipId(), person.subject()).orElseThrow(this::invalid);
            entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
            previous = person.membershipId();
        }
    }

    private void requireNoWork(String memberId) {
        members.findById(memberId).ifPresent(eligibility::requireEligible);
    }

    String resolveRecipient(AuthenticatedIdentity recipient) {
        Membership existing = members.findBySubject(recipient.userId()).orElse(null);
        if (existing != null) {
            requireNoWork(existing.membershipId());
            if (AccountStatusGuard.isAdminLocked(existing)) {
                // Khóa bởi admin: nhận lời mời không tự mở khóa được.
                throw AccountStatusGuard.accountLocked();
            }
            if ("SUSPENDED".equals(existing.status())) {
                throw AccountStatusGuard.accountSuspended(existing.suspendedUntil());
            }
            if ("INACTIVE".equals(existing.status())) {
                if (!"WORK_ENDED".equals(existing.statusReason())) {
                    throw conflict("MEMBER_RESTRICTED");
                }
                // Lời mời hợp lệ cho phép kích hoạt lại INACTIVE vòng đời,
                // nhưng chỉ commit cùng phân công và Role mới.
                existing.status("ACTIVE");
                existing.statusReason(null);
                existing.statusOrigin(null);
                members.saveAndFlush(existing);
            } else if (!"ACTIVE".equals(existing.status())) {
                throw conflict("MEMBER_RESTRICTED");
            }
        }
        return memberWriter.resolveVerifiedIdentity(recipient.userId());
    }

    private void enqueueMerchantStaffIdentity(WorkingContextView work, String subject) {
        String assignmentId = work.workingId();
        String eventId = UUID.nameUUIDFromBytes(("merchant-staff:" + assignmentId)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        if (identityOutbox.findPayload(eventId).isPresent()) throw conflict("STAFF_IDENTITY_EVENT_ALREADY_EXISTS");
        if (work.version() == null) throw conflict("STAFF_ASSIGNMENT_VERSION_REQUIRED");
        Instant now = Instant.now();
        Map<String, Object> payload = Map.of("eventId", eventId, "eventType", "IDENTITY_ROLE_ASSIGNMENT_REQUESTED",
                "eventVersion", 1, "occurredAt", java.util.Date.from(now), "source", "MERCHANT_SERVICE",
                "correlationId", assignmentId, "data", Map.of("keycloakUserId", subject, "role", "MERCHANT_STAFF"));
        identityOutbox.append(new CreateOutboxEventCommand(eventId, "IDENTITY_ROLE_ASSIGNMENT_REQUESTED", 1, 1,
                "MERCHANT_SERVICE", "MERCHANT_MEMBERSHIP", assignmentId, work.version(),
                "identity.role-assignment.requested.v1", assignmentId,
                java.time.LocalDateTime.ofInstant(now, java.time.ZoneOffset.UTC), null, payload));
    }

    @Transactional
    public StaffInvitationResponse acceptStaff(String id, String token) {
        AuthenticatedIdentity recipient = identities.currentVerified();
        return identityFence.withinUsers(List.of(recipient.userId()), () -> {
            StaffInvitation observed = staff.findById(id).orElseThrow(this::invalid);
            verifyRecipient(observed.getEmail(), observed.getTokenHash(), token, recipient);
            if (observed.getStatus() == InvitationStatus.ACCEPTED) {
                requireSameRecipient(observed.getCanonicalRecipientId(), recipient);
                return views.staffResponse(observed);
            }
            pending(observed.getStatus().name(), observed.getExpiresAt());
            CurrentActorContext issuer = verifier.verify(observed);
            if (recipient.userId().equals(issuer.subject())) throw invalid();
            List<String> scopeStores = observed.getStoreIds() == null ? List.of() : observed.getStoreIds();
            lockOrganization(observed.getMerchantId(), scopeStores, issuer);
            // Fence chỉ khóa tổ chức + role: lời mời đã duyệt không phụ thuộc
            // vị trí hiện tại của issuer. Thứ tự: identity fence, tổ chức,
            // role, Membership/kỳ của người nhận, rồi lời mời.
            return fences.withinMany(observed.getMerchantId(), scopeStores, List.of(),
                    new ArrayList<>(observed.getRoleVersions().keySet()), List.of(), List.of(recipient.userId()), () -> {
                lockRecipientMembership(recipient);
                StaffInvitation invitation = lockedStaff(id);
                verifyRecipient(invitation.getEmail(), invitation.getTokenHash(), token, recipient);
                if (invitation.getStatus() == InvitationStatus.ACCEPTED) {
                    requireSameRecipient(invitation.getCanonicalRecipientId(), recipient);
                    return views.staffResponse(invitation);
                }
                pending(invitation.getStatus().name(), invitation.getExpiresAt());
                approvals.acceptApprovedInvitation(invitation.getApprovalRequestId(), invitation.getMerchantId(),
                        invitation.getInvitedBy(), id, invitation.getApprovedProposalHash(), () -> {
                    String memberId = resolveRecipient(recipient);
                    WorkingContextView work = workingWriter.joinWorking(
                            new JoinWorkingRequest(id, MembershipDomain.MERCHANT, token));
                    enqueueMerchantStaffIdentity(work, recipient.userId());
                    invitation.setCanonicalRecipientId(memberId);
                    invitation.setAcceptedWorkingId(work.workingId());
                    invitation.setAcceptedIdentityId(recipient.userId());
                    invitation.setAcceptedAt(Instant.now());
                    invitation.setUpdatedAt(Instant.now());
                    invitation.setStatus(InvitationStatus.ACCEPTED);
                    staff.saveAndFlush(invitation);
                    recipients.clear(MembershipDomain.MERCHANT, id);
                    audit.recordInvitationRecipientChange(invitation.getMerchantId(), id, "ACCEPT_INVITATION", memberId);
                });
                return views.staffResponse(invitation);
            });
        });
    }

    @Transactional
    public InvitationReadService.StoreInvitationResponse acceptStore(String id, String token) {
        AuthenticatedIdentity recipient = identities.currentVerified();
        return identityFence.withinUsers(List.of(recipient.userId()), () -> {
            StoreInvitation observed = storeInvitations.findById(id).orElseThrow(this::invalid);
            verifyRecipient(observed.getEmail(), observed.getTokenHash(), token, recipient);
            var binding = bindings.findActiveAssignmentByStoreId(observed.getStoreId()).orElseThrow(this::invalid);
            String merchantId = binding.merchantId();
            if ("ACCEPTED".equals(observed.getStatus())) {
                requireSameRecipient(observed.getCanonicalRecipientId(), recipient);
                return views.storeResponse(observed, merchantId);
            }
            pending(observed.getStatus(), observed.getExpiresAt());
            CurrentActorContext issuer = verifier.verify(observed, merchantId);
            if (recipient.userId().equals(issuer.subject())) throw invalid();
            lockOrganization(merchantId, List.of(observed.getStoreId()), issuer);
            // Thứ tự khóa acceptStore: identity fence, tổ chức/branch
            // (Group, Merchant, Store), role, Membership/kỳ người nhận,
            // cuối cùng lời mời. Không khóa issuer để lời mời đã duyệt
            // không chết oan khi issuer đổi vị trí.
            return fences.withinMany(merchantId, List.of(observed.getStoreId()), List.of(),
                    new ArrayList<>(observed.getRoleProposal().keySet()), List.of(), List.of(recipient.userId()), () -> {
                lockRecipientMembership(recipient);
                StoreInvitation invitation = lockedStore(id);
                verifyRecipient(invitation.getEmail(), invitation.getTokenHash(), token, recipient);
                if ("ACCEPTED".equals(invitation.getStatus())) {
                    requireSameRecipient(invitation.getCanonicalRecipientId(), recipient);
                    return views.storeResponse(invitation, merchantId);
                }
                pending(invitation.getStatus(), invitation.getExpiresAt());
                approvals.acceptApprovedInvitation(invitation.getApprovalRequestId(), merchantId,
                        invitation.getInvitedBy(), id, invitation.getProposalHash(), () -> {
                    String memberId = resolveRecipient(recipient);
                    WorkingContextView work = workingWriter.joinWorking(
                            new JoinWorkingRequest(id, MembershipDomain.STORE, token));
                    invitation.setCanonicalRecipientId(memberId);
                    invitation.setAcceptedWorkingId(work.workingId());
                    invitation.setAcceptedAt(Instant.now());
                    invitation.setStatus("ACCEPTED");
                    storeInvitations.saveAndFlush(invitation);
                    nativeIdentity.recompute(recipient.userId());
                    recipients.clear(MembershipDomain.STORE, id);
                    audit.recordInvitationRecipientChange(merchantId, id, "ACCEPT_INVITATION", memberId);
                });
                return views.storeResponse(invitation, merchantId);
            });
        });
    }

    @Transactional
    public StaffInvitationResponse declineStaff(String id, String token) {
        var recipient = identities.currentVerified();
        return identityFence.withinUsers(List.of(recipient.userId()), () -> {
            StaffInvitation invitation = lockedStaff(id);
            verifyRecipient(invitation.getEmail(), invitation.getTokenHash(), token, recipient);
            pending(invitation.getStatus().name(), invitation.getExpiresAt());
            approvals.verifyInvitationApproval(invitation.getApprovalRequestId(), invitation.getMerchantId(),
                    invitation.getInvitedBy(), id, invitation.getApprovedProposalHash());
            invitation.setStatus(InvitationStatus.DECLINED);
            invitation.setUpdatedAt(Instant.now());
            staff.saveAndFlush(invitation);
            notifications.withdrawSource(SourceKind.MERCHANT_INVITATION, id);
            recipients.clear(MembershipDomain.MERCHANT, id);
            audit.recordInvitationRecipientChange(invitation.getMerchantId(), id, "DECLINE_INVITATION", null);
            return views.staffResponse(invitation);
        });
    }

    @Transactional
    public InvitationReadService.StoreInvitationResponse declineStore(String id, String token) {
        var recipient = identities.currentVerified();
        return identityFence.withinUsers(List.of(recipient.userId()), () -> {
            StoreInvitation invitation = lockedStore(id);
            verifyRecipient(invitation.getEmail(), invitation.getTokenHash(), token, recipient);
            pending(invitation.getStatus(), invitation.getExpiresAt());
            var binding = bindings.findActiveAssignmentByStoreId(invitation.getStoreId()).orElseThrow(this::invalid);
            approvals.verifyInvitationApproval(invitation.getApprovalRequestId(), binding.merchantId(),
                    invitation.getInvitedBy(), id, invitation.getProposalHash());
            invitation.setStatus("DECLINED");
            storeInvitations.saveAndFlush(invitation);
            notifications.withdrawSource(SourceKind.STORE_INVITATION, id);
            recipients.clear(MembershipDomain.STORE, id);
            audit.recordInvitationRecipientChange(binding.merchantId(), id, "DECLINE_INVITATION", null);
            return views.storeResponse(invitation, binding.merchantId());
        });
    }

    private CurrentActorContext manager(String merchantId, String storeId) {
        CurrentActorContext actor = contexts.refreshCurrentContext(actors.current());
        if (actor == null || merchantId == null || !merchantId.equals(actor.merchantId())
                || (storeId == null && !List.of("GROUP", "MERCHANT", "BUSINESS").contains(actor.membershipScope()))
                || ("STORE".equals(actor.membershipScope()) && !Objects.equals(storeId, actor.storeId()))) throw invalid();
        if ("GROUP".equals(actor.membershipScope())) {
            branches.findActiveMerchantBranch(merchantId)
                    .filter(branch -> actor.groupId() != null && actor.groupId().equals(branch.groupId()))
                    .orElseThrow(this::invalid);
        }
        return actor;
    }

    private void requirePermission(CurrentActorContext actor, String action) {
        if (!permissions.allowed(actor, action)) throw invalid();
    }

    @Transactional
    public StaffInvitationResponse manageStaff(String id, Long version, boolean reissue) {
        StaffInvitation observed = staff.findById(id).orElseThrow(this::invalid);
        CurrentActorContext actor = manager(observed.getMerchantId(), null);
        List<String> targetStores = observed.getStoreIds() == null ? List.of() : observed.getStoreIds();
        List<String> roleIds = observed.getRoleVersions() == null ? List.of() : new ArrayList<>(observed.getRoleVersions().keySet());
        return fences.withinMany(actor.merchantId(), targetStores, List.of(actor), roleIds, List.of(), () -> {
            manager(observed.getMerchantId(), null);
            StaffInvitation invitation = lockedStaff(id);
            requirePermission(actor, "MEMBERSHIP_INVITATION");
            if (!actor.merchantId().equals(invitation.getMerchantId()) || !Objects.equals(version, invitation.getVersion()))
                throw conflict("INVITATION_VERSION_CHANGED");
            if (!reissue) {
                if (invitation.getStatus() != InvitationStatus.PENDING) throw conflict("INVITATION_NOT_PENDING");
                invitation.setStatus(InvitationStatus.REVOKED);
                invitation.setUpdatedAt(Instant.now());
                staff.saveAndFlush(invitation);
                // Token/link cũ mất hiệu lực theo trạng thái; thư xếp hàng bị hủy cùng transaction.
                notifications.withdrawSource(SourceKind.MERCHANT_INVITATION, id);
                recipients.clear(MembershipDomain.MERCHANT, id);
                audit.recordInvitationManagerChange(invitation.getMerchantId(), id, "REVOKE_INVITATION");
                return views.staffResponse(invitation);
            }
            requirePermission(actor, "ROLE_ASSIGN");
            // Quản lý đủ quyền cùng nhánh được gửi lại, không khóa cứng
            // issuer; nhưng không hồi sinh DECLINED/REVOKED/EXPIRED và phải
            // qua cooldown 5 phút.
            InvitationResendPolicy.requireResendable(invitation.getStatus().name(), invitation.getExpiresAt(),
                    invitation.getLastSentAt(), Instant.now());
            verifier.verify(invitation);
            eligibility.requireEligibleByEmail(invitation.getEmail(), actor.subject());
            if (staff.existsByMerchantIdAndEmailIgnoreCaseAndStatusAndExpiresAtAfterAndInvitationIdNot(
                    invitation.getMerchantId(), invitation.getEmail(), InvitationStatus.PENDING, Instant.now(), id))
                throw conflict("INVITATION_ALREADY_PENDING");
            notifications.requireSafeReissue(SourceKind.MERCHANT_INVITATION, id, invitation.getGeneration());
            if (!tokens.configured()) throw new BusinessException("INVITATION_TOKEN_KEY_NOT_CONFIGURED", HttpStatus.SERVICE_UNAVAILABLE);
            invitation.setGeneration(UUID.randomUUID().toString());
            invitation.setTokenHash(tokens.hash(tokens.deliveryToken(id, invitation.getGeneration())));
            invitation.setStatus(InvitationStatus.PENDING);
            invitation.setExpiresAt(Instant.now().plus(Duration.ofDays(7)));
            invitation.setLastSentAt(Instant.now());
            invitation.setUpdatedAt(Instant.now());
            invitation.setDeliveryStatus("QUEUED");
            invitation.setDeliveryAttempts(0);
            invitation.setDeliveryErrorCode(null);
            invitation.setDeliveryLeaseUntil(null);
            invitation.setDeliveryNextAttemptAt(Instant.now());
            recipients.clear(MembershipDomain.MERCHANT, id);
            staff.saveAndFlush(invitation);
            delivery.enqueueApprovedInvitation("MERCHANT_INVITATION", id);
            audit.recordInvitationManagerChange(invitation.getMerchantId(), id, "REISSUE_INVITATION");
            return views.staffResponse(invitation);
        });
    }

    @Transactional
    public InvitationReadService.StoreInvitationResponse manageStore(String storeId, String id, Long version, boolean reissue) {
        var binding = bindings.findActiveAssignmentByStoreId(storeId).orElseThrow(this::invalid);
        CurrentActorContext actor = manager(binding.merchantId(), storeId);
        StoreInvitation observed = storeInvitations.findById(id).orElseThrow(this::invalid);
        if (!storeId.equals(observed.getStoreId())) throw invalid();
        List<String> roleIds = observed.getRoleProposal() == null ? List.of() : new ArrayList<>(observed.getRoleProposal().keySet());
        return fences.within(actor.merchantId(), storeId, List.of(actor), roleIds, List.of(), () -> {
            StoreInvitation invitation = lockedStore(id);
            requirePermission(actor, "MEMBERSHIP_INVITATION");
            if (!storeId.equals(invitation.getStoreId()) || !Objects.equals(version, invitation.getVersion()))
                throw conflict("INVITATION_VERSION_CHANGED");
            if (!reissue) {
                if (!"PENDING".equals(invitation.getStatus())) throw conflict("INVITATION_NOT_PENDING");
                invitation.setStatus("REVOKED");
                storeInvitations.saveAndFlush(invitation);
                notifications.withdrawSource(SourceKind.STORE_INVITATION, id);
                recipients.clear(MembershipDomain.STORE, id);
                audit.recordInvitationManagerChange(binding.merchantId(), id, "REVOKE_INVITATION");
                return views.storeResponse(invitation, binding.merchantId());
            }
            requirePermission(actor, "ROLE_ASSIGN");
            InvitationResendPolicy.requireResendable(invitation.getStatus(), invitation.getExpiresAt(),
                    invitation.getLastSentAt(), Instant.now());
            verifier.verify(invitation, binding.merchantId());
            eligibility.requireEligibleByEmail(invitation.getEmail(), actor.subject());
            if (storeInvitations.existsByStoreIdAndEmailIgnoreCaseAndStatusAndExpiresAtAfterAndInvitationIdNot(
                    storeId, invitation.getEmail(), "PENDING", Instant.now(), id))
                throw conflict("INVITATION_ALREADY_PENDING");
            notifications.requireSafeReissue(SourceKind.STORE_INVITATION, id, invitation.getGeneration());
            if (!tokens.configured()) throw new BusinessException("INVITATION_TOKEN_KEY_NOT_CONFIGURED", HttpStatus.SERVICE_UNAVAILABLE);
            invitation.setGeneration(UUID.randomUUID().toString());
            invitation.setTokenHash(tokens.hash(tokens.deliveryToken(id, invitation.getGeneration())));
            invitation.setStatus("PENDING");
            invitation.setExpiresAt(Instant.now().plus(Duration.ofDays(7)));
            invitation.setLastSentAt(Instant.now());
            recipients.clear(MembershipDomain.STORE, id);
            storeInvitations.saveAndFlush(invitation);
            delivery.enqueueApprovedInvitation("STORE_INVITATION", id);
            audit.recordInvitationManagerChange(binding.merchantId(), id, "REISSUE_INVITATION");
            return views.storeResponse(invitation, binding.merchantId());
        });
    }

    /**
     * Hết hạn lời mời staff/store còn PENDING: khóa từng dòng, chuyển EXPIRED,
     * rút thư xếp hàng và xóa recipient projection trong cùng transaction.
     * Accept/decline đồng thời bị chặn bởi lock + kiểm tra pending/expiry.
     */
    @org.springframework.scheduling.annotation.Scheduled(
            cron = "${membership.invitation.expiry-cron:0 */5 * * * *}", zone = "UTC")
    @Transactional
    public void expireDueInvitations() {
        var now = Instant.now();
        var page = org.springframework.data.domain.PageRequest.of(0, 200);
        for (String id : staff.findDueExpiryIds(InvitationStatus.PENDING, now, page)) {
            var invitation = lockedStaff(id);
            if (invitation.getStatus() != InvitationStatus.PENDING
                    || invitation.getExpiresAt() == null || invitation.getExpiresAt().isAfter(now)) continue;
            invitation.setStatus(InvitationStatus.EXPIRED);
            invitation.setUpdatedAt(now);
            staff.saveAndFlush(invitation);
            notifications.withdrawSource(SourceKind.MERCHANT_INVITATION, id);
            recipients.clear(MembershipDomain.MERCHANT, id);
        }
        for (String id : storeInvitations.findDueExpiryIds("PENDING", now, page)) {
            var invitation = lockedStore(id);
            if (!"PENDING".equals(invitation.getStatus())
                    || invitation.getExpiresAt() == null || invitation.getExpiresAt().isAfter(now)) continue;
            invitation.setStatus("EXPIRED");
            storeInvitations.saveAndFlush(invitation);
            notifications.withdrawSource(SourceKind.STORE_INVITATION, id);
            recipients.clear(MembershipDomain.STORE, id);
        }
    }

    @Transactional(readOnly = true)
    public Page<InvitationReadService.StoreInvitationResponse> listStore(String storeId, Pageable pageable) {
        var binding = bindings.findActiveAssignmentByStoreId(storeId).orElseThrow(this::invalid);
        CurrentActorContext actor = manager(binding.merchantId(), storeId);
        requirePermission(actor, "MEMBERSHIP_DIRECTORY");
        return storeInvitations.findByStoreId(storeId, pageable).map(invitation -> views.storeResponse(invitation, binding.merchantId()));
    }
}
