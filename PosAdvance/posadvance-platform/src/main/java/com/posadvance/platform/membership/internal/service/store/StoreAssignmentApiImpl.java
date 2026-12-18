package com.posadvance.platform.membership.internal.service.store;

import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.invitation.InvitationWriteApi;
import com.posadvance.platform.membership.api.store.StoreAssignmentQueryApi;
import com.posadvance.platform.membership.api.store.StoreAssignmentWriteApi;
import com.posadvance.platform.membership.internal.repository.store.StoreAssignmentRepository;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import com.posadvance.platform.workflow.api.ApprovalApi;
import com.posadvance.platform.common.spi.IdentityRoleOutboxPort;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.identity.NativeStoreIdentityApi;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.role.RoleAuditWriteApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.role.MemberRoleRepository;
import com.posadvance.platform.store.api.dto.StoreAuditApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class StoreAssignmentApiImpl implements StoreAssignmentQueryApi, StoreAssignmentWriteApi {
    private final StoreAssignmentRepository assignments;
    private final StoreQueryApi stores;
    private final MerchantStoreAssignmentApi bindings;
    private final MerchantQueryApi merchants;
    private final ApprovalApi approvals;
    private final InvitationWriteApi invitationWriter;
    private final IdentityRoleOutboxPort identityOutbox;
    private final NativeIdentityFenceApi identityFence;
    private final NativeStoreIdentityApi nativeIdentity;
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final MemberContextRepository memberContexts;
    private final MemberRoleRepository memberRoles;
    private final RoleAuditWriteApi roleAudit;
    private final StoreAuditApi storeAudit;
    private final EntityManager entityManager;

    @Override
    public boolean isAssignmentOfSubject(String assignmentId, String storeId, String subject) {
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();
        if (subject == null || !subject.equals(jwt.getSubject())) {
            return false;
        }
        return assignments.isAssignmentOfSubject(assignmentId, storeId, subject);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findCurrentWorkingStoreIds() {
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();
        String subject = jwt.getSubject();

        if (subject == null || subject.isBlank()) {
            throw new BusinessException("VERIFIED_MEMBERSHIP_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }

        if (!Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"))) {
            throw new BusinessException("EMAIL_VERIFICATION_REQUIRED", HttpStatus.FORBIDDEN);
        }

        List<String> storeIds = assignments.findWorkingStoreIdsBySubject(subject);

        if (storeIds.isEmpty()) {
            return List.of();
        }

        Map<String, StoreSummaryDto> storeDetails = stores.findStoresByIds(storeIds);

        List<String> activeStoreIds = new ArrayList<>();
        for (String storeId : storeIds) {
            StoreSummaryDto store = storeDetails.get(storeId);
            if (store != null && store.status() == StoreStatus.ACTIVE) {
                activeStoreIds.add(storeId);
            }
        }
        
        return List.copyOf(activeStoreIds);
    }

    @Override
    public String storeAssignmentIdentity(String assignmentId) {
        return assignments.findMembershipId(assignmentId)
                .orElseThrow(() -> new BusinessException("STORE_ASSIGNMENT_IDENTITY_REQUIRED", HttpStatus.CONFLICT));
    }

    @Override
    public String activateStoreAssignment(String subject, String storeId, String issuerAssignmentId,
            String invitationId, String token) {
        String membershipId = invitationWriter.reserveVerifiedInvitation(
                MembershipDomain.STORE, invitationId, storeId, subject, token);
        var binding = bindings.findActiveAssignmentByStoreId(storeId)
                .orElseThrow(() -> new BusinessException("STORE_BINDING_REQUIRED", HttpStatus.FORBIDDEN));
        approvals.requireInvitationExecution("STORE_INVITATION", binding.merchantId(), invitationId, issuerAssignmentId);
        stores.lockActiveStore(storeId);
        bindings.lockActiveBinding(binding.merchantId(), storeId);
        String id = assignments.activate(storeId, binding.merchantId(), membershipId, issuerAssignmentId, "STORE", null);
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new BusinessException("STORE_ASSIGNMENT_TRANSACTION_REQUIRED", HttpStatus.CONFLICT);
        }
        // Caller gắn Role sau khi method trả về; kiểm tra và ghi outbox trước commit để thiếu Role phải rollback.
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void beforeCommit(boolean readOnly) {
                        if (readOnly) throw new BusinessException("STORE_ASSIGNMENT_TRANSACTION_REQUIRED", HttpStatus.CONFLICT);
                        long version = assignments.findVersion(id).orElseThrow(() ->
                                new BusinessException("STORE_ASSIGNMENT_VERSION_REQUIRED", HttpStatus.CONFLICT));
                        identityOutbox.nativeStoreAccepted(id, storeId, subject, version);
                    }
                });
        return id;
    }

    @Override
    @RequirePermission(action = "MEMBERSHIP_TERMINATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public long terminateStoreAssignment(String assignmentId, String storeId, long expectedVersion) {
        var observed = assignments.findIdentityAssignment(assignmentId, storeId).orElseThrow(() ->
                new BusinessException("STORE_ASSIGNMENT_NOT_FOUND", HttpStatus.CONFLICT));
        return identityFence.withinUsers(List.of(observed.subject()), () -> {
            var current = assignments.findIdentityAssignment(assignmentId, storeId).orElseThrow(() ->
                    new BusinessException("STORE_ASSIGNMENT_NOT_FOUND", HttpStatus.CONFLICT));
            if (!java.util.Objects.equals(observed.subject(), current.subject())
                    || !java.util.Objects.equals(observed.membershipId(), current.membershipId())
                    || !java.util.Objects.equals(observed.sourceDomain(), current.sourceDomain())
                    || !java.util.Objects.equals(observed.merchantAssignmentId(), current.merchantAssignmentId())
                    || !("STORE".equals(current.sourceDomain()) || "MERCHANT".equals(current.sourceDomain()))) {
                throw new BusinessException("STORE_ASSIGNMENT_ORIGIN_REVIEW_REQUIRED", HttpStatus.CONFLICT);
            }
            if (!"STORE".equals(current.sourceDomain())) {
                throw new BusinessException("STORE_TERMINATION_REQUIRES_MERCHANT_LIFECYCLE", HttpStatus.CONFLICT);
            }
            var actor = actors.current();
            if (actor == null || actor.membershipId() == null || actor.membershipId().equals(current.membershipId())
                    || ("STORE".equals(actor.membershipScope()) && !storeId.equals(actor.storeId()))) {
                throw new BusinessException("STORE_ASSIGNMENT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            merchants.lockActiveMerchant(actor.merchantId());
            var storeIds = new java.util.TreeSet<String>();
            storeIds.add(storeId);
            if (actor.storeId() != null) storeIds.add(actor.storeId());
            for (String id : storeIds) stores.lockActiveStore(id);
            for (String id : storeIds) bindings.lockActiveBinding(actor.merchantId(), id);
            var decision = authorization.lockAndAuthorize("MEMBERSHIP_TERMINATION", actor.storeId(), actor.subject());
            if (decision == null || !decision.isAllowed() || !actor.merchantId().equals(decision.merchantId())
                    || !actor.membershipId().equals(decision.membershipId())) {
                throw new BusinessException("STORE_ASSIGNMENT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            var member = memberContexts.lockMember(current.membershipId(), current.subject()).orElseThrow(() ->
                    new BusinessException("MEMBER_NOT_FOUND", HttpStatus.CONFLICT));
            entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
            if (memberContexts.countWorkingStoreAssignments(current.membershipId()) != 1
                    || memberContexts.countWorkingMerchantAssignments(current.membershipId()) != 0
                    || memberContexts.countWorkingGroupAssignments(current.membershipId()) != 0) {
                throw new BusinessException("MEMBER_MULTIPLE_WORKPLACES", HttpStatus.CONFLICT);
            }
            var roles = memberRoles.lockForWorkAssignment(current.membershipId(), assignmentId, MembershipDomain.STORE.name());
            com.posadvance.platform.membership.internal.entity.MembershipRolesAssignment active = null;
            for (var role : roles) {
                entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
                if ("ACTIVE".equals(role.getStatus()) && role.getRevokedAt() != null) {
                    throw new BusinessException("ROLE_ASSIGNMENT_STATE_INVALID", HttpStatus.CONFLICT);
                }
                if ("ACTIVE".equals(role.getStatus()) && role.getRevokedAt() == null) {
                    if (active != null) throw new BusinessException("MULTIPLE_ACTIVE_ROLES", HttpStatus.CONFLICT);
                    active = role;
                }
            }
            long version = assignments.terminate(assignmentId, storeId, expectedVersion);
            if (active != null) {
                active.setStatus("INACTIVE");
                active.setRevokedAt(java.time.LocalDateTime.now());
                active.setRevokedBy(actor.membershipId());
                roleAudit.recordMemberRoleChange(current.membershipId(), active.getRoleId(), "ROLE_TERMINATION", active.getRoleId(), null);
            }
            // Chỉ ACTIVE mới xuống INACTIVE vòng đời; khóa admin/đình chỉ
            // không bị chấm dứt phân công ghi đè mất origin/mốc hết hạn.
            if ("ACTIVE".equals(member.status())) {
                member.status("INACTIVE");
                member.statusOrigin("LIFECYCLE");
            }
            nativeIdentity.recompute(current.subject());
            var audit = new StoreAuditApi.Entry();
            audit.setStoreId(storeId);
            audit.setMerchantIdAtAction(actor.merchantId());
            audit.setActorDomain(actor.membershipDomain().name());
            audit.setActorMembershipId(actor.membershipId());
            audit.setAction("TERMINATE_STORE_ASSIGNMENT");
            audit.setResourceType("STORE_ASSIGNMENT");
            audit.setResourceId(assignmentId);
            audit.setOccurredAt(java.time.Instant.now());
            storeAudit.append(audit);
            return version;
        });
    }
}
