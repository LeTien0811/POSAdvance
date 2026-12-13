package com.posadvance.platform.membership.internal.service.identity;

import com.posadvance.platform.common.event.NativeStoreIdentityDesiredStateChanged;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.identity.NativeIdentitySyncContracts.*;
import com.posadvance.platform.membership.api.identity.NativeStoreIdentityApi;
import com.posadvance.platform.membership.internal.entity.NativeIdentityState;
import com.posadvance.platform.membership.internal.repository.NativeIdentityStateRepository;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.store.StoreAssignmentRepository;
import com.posadvance.platform.membership.internal.repository.role.MemberRoleRepository;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NativeIdentityCoordinator implements NativeStoreIdentityApi {
    private final NativeIdentityStateRepository states;
    private final MemberContextRepository members;
    private final MemberWorkingContextRepository workings;
    private final StoreAssignmentRepository assignments;
    private final MemberRoleRepository memberRoles;
    private final BusinessRoleQueryApi roles;
    private final NativeIdentityFenceApi fence;
    private final MerchantStoreAssignmentApi bindings;
    private final StoreQueryApi stores;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    @Value("${identity.store.claim-duration:PT1M}")
    private Duration claimDuration;

    @Value("${identity.store.reconcile-age:PT15M}")
    private Duration reconcileAge;

    private BusinessException unavailable(String code) {
        return new BusinessException(code, HttpStatus.SERVICE_UNAVAILABLE);
    }

    private NativeIdentityState locked(String subject) {
        var state = states.lock(subject).orElseThrow(() -> unavailable("NATIVE_IDENTITY_STATE_NOT_READY"));
        entityManager.refresh(state, LockModeType.PESSIMISTIC_WRITE);
        return state;
    }

    private boolean roleRequired(String subject) {
        var current = members.findBySubject(subject).map(member ->
                workings.findByMemberIdAndWorkingStatusIn(member.membershipId(), List.of("PENDING", "WORKING")))
                .orElse(List.of());
        if (current.size() > 1) throw unavailable("MEMBER_MULTIPLE_WORKPLACES");
        if (!current.isEmpty()) {
            var work = current.getFirst();
            if (!"STORE".equals(work.getWorkingScope()) || !"STORE".equals(work.getInvitationDomain())
                    || !"WORKING".equals(work.getWorkingStatus())) return false;
            var binding = bindings.findActiveAssignmentByStoreId(work.getWorkingSpaceId())
                    .orElseThrow(() -> unavailable("STORE_BINDING_REQUIRED"));
            if (stores.findStatus(work.getWorkingSpaceId()) != StoreStatus.ACTIVE
                    || !roles.isUsableForNativeStore(work.getRoleId(), binding.merchantId())) {
                throw unavailable("NATIVE_MEMBER_ROLE_NOT_USABLE");
            }
            return true;
        }
        // Giữ projection IAM cũ cho bản ghi chưa di trú. Authorization không sử dụng projection này.
        if (assignments.countWorkingUnknownOrigin(subject) != 0) {
            throw unavailable("STORE_ASSIGNMENT_ORIGIN_REVIEW_REQUIRED");
        }

        var work = assignments.findActiveNativeAssignments(subject);
        if (work.size() > 1) {
            throw unavailable("MEMBER_MULTIPLE_WORKPLACES");
        }

        if (work.isEmpty()) {
            return false;
        }

        var assignment = work.getFirst();
        var binding = bindings.findActiveAssignmentByStoreId(assignment.storeId())
                .orElseThrow(() -> unavailable("STORE_BINDING_REQUIRED"));
        if (stores.findStatus(assignment.storeId()) != StoreStatus.ACTIVE) {
            throw unavailable("NATIVE_STORE_NOT_ACTIVE");
        }

        var linkedRoles = memberRoles.findActiveForWorkAssignment(assignment.membershipId(), assignment.assignmentId(),
                "STORE");
        if (linkedRoles.size() != 1
                || !roles.isUsableForNativeStore(linkedRoles.getFirst().getRoleId(), binding.merchantId())) {
            throw unavailable("NATIVE_MEMBER_ROLE_NOT_USABLE");
        }

        return true;
    }

    private void requireMutable(NativeIdentityState state) {
        if (Set.of("DISPATCHED", "UNKNOWN").contains(state.getPhase())) {
            throw unavailable("IDENTITY_RECONCILIATION_IN_FLIGHT");
        }

        if ("CLAIMED".equals(state.getPhase())) {
            if (state.getLeaseUntil() != null && state.getLeaseUntil().isAfter(Instant.now())) {
                throw unavailable("IDENTITY_RECONCILIATION_IN_FLIGHT");
            }

            state.setPhase("IDLE");
            state.setLeaseToken(null);
            state.setLeaseUntil(null);
        } else if (!"IDLE".equals(state.getPhase())) {
            throw unavailable("IDENTITY_STATE_INVALID");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void nativeStoreAccepted(String assignmentId, String storeId, String subject, long version) {
        fence.requireHeld(subject);
        UUID.fromString(subject);
        var binding = bindings.findActiveAssignmentByStoreId(storeId)
                .orElseThrow(() -> unavailable("STORE_BINDING_REQUIRED"));
        if (!storeId.equals(binding.storeId()) || stores.findStatus(storeId) != StoreStatus.ACTIVE
                || !assignments.isActiveNativeAssignment(assignmentId, storeId, subject, version)) {
            throw unavailable("PERSISTED_NATIVE_ASSIGNMENT_REQUIRED");
        }

        recompute(subject);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recompute(String subject) {
        fence.requireHeld(subject);
        entityManager.flush();
        var state = locked(subject);
        requireMutable(state);
        state.setRoleRequired(roleRequired(subject));
        state.setRevision(Math.addExact(state.getRevision(), 1));
        state.setUpdatedAt(Instant.now());
        events.publishEvent(
                new NativeStoreIdentityDesiredStateChanged(subject, state.getRevision(), state.isRoleRequired()));
    }

    @Transactional
    public Lease claim(String subject) {
        UUID.fromString(subject);
        var state = locked(subject);
        if (state.getRevision() < 1)
            throw unavailable("NATIVE_IDENTITY_BOOTSTRAP_REQUIRED");
        requireMutable(state);
        if (state.isRoleRequired() != roleRequired(subject))
            throw unavailable("NATIVE_IDENTITY_SOURCE_DRIFT");
        if (claimDuration == null || claimDuration.isNegative() || claimDuration.isZero())
            throw unavailable("IDENTITY_CLAIM_CONFIGURATION_REQUIRED");
        state.setPhase("CLAIMED");
        state.setLeaseToken(UUID.randomUUID().toString());
        state.setLeaseUntil(Instant.now().plus(claimDuration));
        state.setUpdatedAt(Instant.now());
        return new Lease(subject, state.getRevision(), state.isRoleRequired(), state.getLeaseToken(), state.getPhase());
    }

    private NativeIdentityState owned(Attempt attempt) {
        var state = locked(attempt.keycloakUserId());
        if (attempt.revision() != state.getRevision() || attempt.token() == null
                || !attempt.token().equals(state.getLeaseToken())) {
                    throw unavailable("IDENTITY_LEASE_CHANGED");
                }

        return state;
    }

    @Transactional
    public Result dispatch(Attempt attempt) {
        var state = owned(attempt);
        if (!"CLAIMED".equals(state.getPhase()) || state.getLeaseUntil() == null
                || !state.getLeaseUntil().isAfter(Instant.now()))
            throw unavailable("IDENTITY_CLAIM_EXPIRED");
        if (state.isRoleRequired() != roleRequired(state.getKeycloakUserId()))
            throw unavailable("NATIVE_IDENTITY_SOURCE_DRIFT");
        state.setPhase("DISPATCHED");
        state.setLeaseUntil(null);
        state.setUpdatedAt(Instant.now());
        return new Result(state.getKeycloakUserId(), state.getRevision(), state.getPhase());
    }

    @Transactional
    public Result complete(Completion completion) {
        var state = locked(completion.keycloakUserId());
        if ("IDLE".equals(state.getPhase()) && state.getSynchronizedRevision() == completion.revision()
                && state.getRevision() == completion.revision()
                && Objects.equals(state.getOperationReference(), completion.operationReference()))
            return new Result(state.getKeycloakUserId(), state.getRevision(), "SYNCHRONIZED");
        if (state.getRevision() != completion.revision() || completion.token() == null
                || !completion.token().equals(state.getLeaseToken()))
            throw unavailable("IDENTITY_LEASE_CHANGED");
        boolean allowed = completion.mutationCompleted()
                ? Set.of("DISPATCHED", "UNKNOWN").contains(state.getPhase())
                : "CLAIMED".equals(state.getPhase());
        if (!allowed || completion.observedPresent() != state.isRoleRequired()
                || state.isRoleRequired() != roleRequired(state.getKeycloakUserId()))
            throw unavailable("IDENTITY_RESULT_NOT_AUTHORITATIVE");
        state.setSynchronizedRevision(state.getRevision());
        state.setPhase("IDLE");
        state.setLeaseToken(null);
        state.setLeaseUntil(null);
        state.setOperationReference(completion.operationReference());
        state.setUpdatedAt(Instant.now());
        return new Result(state.getKeycloakUserId(), state.getRevision(), "SYNCHRONIZED");
    }

    @Transactional
    public Result unknown(Attempt attempt) {
        var state = owned(attempt);
        if (!Set.of("DISPATCHED", "UNKNOWN").contains(state.getPhase()))
            throw unavailable("IDENTITY_DISPATCH_NOT_STARTED");
        state.setPhase("UNKNOWN");
        state.setLeaseUntil(null);
        state.setUpdatedAt(Instant.now());
        return new Result(state.getKeycloakUserId(), state.getRevision(), state.getPhase());
    }

    @Transactional(readOnly = true)
    public List<Snapshot> due(int size) {
        if (size < 1 || size > 100)
            throw new BusinessException("INVALID_PAGE", HttpStatus.BAD_REQUEST);
        if (reconcileAge == null || reconcileAge.isNegative() || reconcileAge.isZero())
            throw unavailable("IDENTITY_RECONCILE_CONFIGURATION_REQUIRED");
        return states.due(Instant.now().minus(reconcileAge), Instant.now(), PageRequest.of(0, size)).stream()
                .map(this::snapshot).toList();
    }

    @Transactional(readOnly = true)
    public Snapshot snapshot(String subject) {
        return snapshot(states.findById(subject).orElseThrow(() -> unavailable("NATIVE_IDENTITY_STATE_NOT_READY")));
    }

    private Snapshot snapshot(NativeIdentityState state) {
        return new Snapshot(state.getKeycloakUserId(), state.getRevision(), state.isRoleRequired(),
                state.getSynchronizedRevision(), state.getPhase());
    }
}
