package com.posadvance.platform.membership.internal.service.member;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.NativeIdentityStateRepository;
import com.posadvance.platform.membership.internal.repository.store.StoreAssignmentRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.entity.NativeIdentityState;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;

@Service
@RequiredArgsConstructor
class NativeIdentityFence implements NativeIdentityFenceApi {
    private static final Object FENCE_KEY = NativeIdentityFence.class;
    private final JdbcTemplate jdbc;
    private final NativeIdentityStateRepository states;
    private final StoreAssignmentRepository assignments;
    private final MemberContextRepository members;
    private final MemberWorkingContextRepository workings;
    private final EntityManager entityManager;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T withinUsers(List<String> subjects, Supplier<T> body) {
        if (subjects == null || body == null || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw unavailable();
        }
        TreeSet<String> ordered = new TreeSet<>();
        for (String subject : subjects) {
            if (subject == null || subject.isBlank())
                throw unavailable();
            ordered.add(subject);
        }
        if (ordered.isEmpty())
            return body.get();
        @SuppressWarnings("unchecked")
        Set<String> held = (Set<String>) TransactionSynchronizationManager.getResource(FENCE_KEY);
        if (held != null) {
            // Không lấy thêm khóa trong một fence lồng nhau vì sẽ phá thứ tự khóa chung.
            if (!held.containsAll(ordered))
                throw unavailable();
            return body.get();
        }
        for (String subject : ordered) {
            // Khóa theo subject cả khi Member chưa tồn tại; PostgreSQL tự nhả khi kết thúc
            // transaction.
            jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null,
                    "posadvance:member-identity:" + subject);
            jdbc.update("""
                    INSERT INTO store_schema.native_identity_state
                        (keycloak_user_id, revision, role_required, synchronized_revision, phase, updated_at, version)
                    VALUES (?, 0, false, 0, 'IDLE', clock_timestamp(), 0)
                    ON CONFLICT (keycloak_user_id) DO NOTHING
                    """, subject);
            NativeIdentityState state = states.lock(subject).orElseThrow(this::unavailable);
            entityManager.refresh(state, LockModeType.PESSIMISTIC_WRITE);
            requireMutable(state);
            if (assignments.countWorkingUnknownOrigin(subject) != 0) {
                throw new BusinessException("STORE_ASSIGNMENT_ORIGIN_REVIEW_REQUIRED", HttpStatus.CONFLICT);
            }
            var contexts = members.findBySubject(subject).map(member -> workings.findByMemberIdAndWorkingStatusIn(
                    member.membershipId(), List.of("PENDING", "WORKING"))).orElse(List.of());
            if (contexts.size() > 1)
                throw new BusinessException("MEMBER_MULTIPLE_WORKPLACES", HttpStatus.CONFLICT);
            long nativeCount = contexts.isEmpty() ? assignments.countActiveNativeBySubject(subject)
                    : contexts.stream().filter(work -> "STORE".equals(work.getWorkingScope())
                            && "STORE".equals(work.getInvitationDomain())
                            && "WORKING".equals(work.getWorkingStatus())).count();
            if (nativeCount > 1)
                throw new BusinessException("MEMBER_MULTIPLE_WORKPLACES", HttpStatus.CONFLICT);
            boolean required = nativeCount == 1;
            if ((state.getRevision() == 0 && required)
                    || (state.getRevision() > 0 && state.isRoleRequired() != required)) {
                throw new BusinessException("NATIVE_IDENTITY_RECONCILIATION_REQUIRED", HttpStatus.CONFLICT);
            }
        }
        Set<String> locked = Set.copyOf(ordered);
        TransactionSynchronizationManager.bindResource(FENCE_KEY, locked);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void suspend() {
                if (TransactionSynchronizationManager.getResource(FENCE_KEY) == locked)
                    TransactionSynchronizationManager.unbindResource(FENCE_KEY);
            }

            @Override
            public void resume() {
                TransactionSynchronizationManager.bindResource(FENCE_KEY, locked);
            }

            @Override
            public void afterCompletion(int status) {
                if (TransactionSynchronizationManager.getResource(FENCE_KEY) == locked)
                    TransactionSynchronizationManager.unbindResource(FENCE_KEY);
            }
        });
        return body.get();
    }

    @Override
    public void requireHeld(String subject) {
        Object resource = TransactionSynchronizationManager.getResource(FENCE_KEY);
        if (!(resource instanceof Set<?> held) || subject == null || !held.contains(subject))
            throw unavailable();
    }

    private void requireMutable(NativeIdentityState state) {
        if ("DISPATCHED".equals(state.getPhase()) || "UNKNOWN".equals(state.getPhase()))
            throw unavailable();
        if ("CLAIMED".equals(state.getPhase())) {
            if (state.getLeaseUntil() != null && state.getLeaseUntil().isAfter(Instant.now()))
                throw unavailable();
            state.setPhase("IDLE");
            state.setLeaseToken(null);
            state.setLeaseUntil(null);
        } else if (!"IDLE".equals(state.getPhase())) {
            throw unavailable();
        }
    }

    private BusinessException unavailable() {
        return new BusinessException("IDENTITY_FENCE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
    }
}
