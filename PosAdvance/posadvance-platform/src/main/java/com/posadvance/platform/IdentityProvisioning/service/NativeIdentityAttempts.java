package com.posadvance.platform.IdentityProvisioning.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.IdentityProvisioning.dto.NativeIdentitySourceContracts.*;
import com.posadvance.platform.IdentityProvisioning.entity.NativeIdentityAttempt;
import com.posadvance.platform.IdentityProvisioning.repository.NativeIdentityAttemptRepository;

import org.springframework.data.domain.PageRequest;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class NativeIdentityAttempts {
    public record Evidence(String operationId, String user, long revision, String token, boolean required, String phase,
            boolean mutationCompleted, Boolean observedPresent) {
        @Override
        public String toString() {
            return "NativeIdentityEvidence[redacted]";
        }
    }

    private final NativeIdentityAttemptRepository rows;

    @Transactional
    public Evidence start(Lease lease) {
        var a = new NativeIdentityAttempt();
        a.setOperationId(UUID.randomUUID().toString());
        a.setKeycloakUserId(lease.keycloakUserId());
        a.setSourceRevision(lease.revision());
        a.setLeaseToken(lease.token());
        a.setRoleRequired(lease.roleRequired());
        a.setPhase("PREPARED");
        a.setCreatedAt(Instant.now());
        a.setUpdatedAt(Instant.now());
        rows.saveAndFlush(a);
        return view(a);
    }

    @Transactional
    public void dispatched(String id) {
        var a = locked(id);
        if (!"PREPARED".equals(a.getPhase()))
            throw new IllegalStateException("IDENTITY_ATTEMPT_CHANGED");
        a.setPhase("DISPATCHED");
        a.setUpdatedAt(Instant.now());
    }

    @Transactional
    public void providerCompleted(String id) {
        var a = locked(id);
        if (!"DISPATCHED".equals(a.getPhase()))
            throw new IllegalStateException("IDENTITY_ATTEMPT_CHANGED");
        a.setMutationCompleted(true);
        a.setProviderCompletedAt(Instant.now());
        a.setPhase("PROVIDER_COMPLETED");
        a.setUpdatedAt(Instant.now());
    }

    @Transactional
    public void observed(String id, boolean present) {
        var a = locked(id);
        if (!Set.of("PREPARED", "PROVIDER_COMPLETED").contains(a.getPhase()) || present != a.isRoleRequired())
            throw new IllegalStateException("IDENTITY_OBSERVATION_MISMATCH");
        a.setObservedPresent(present);
        a.setPhase("RESULT_OBSERVED");
        a.setUpdatedAt(Instant.now());
    }

    @Transactional
    public void unknown(String id) {
        var a = locked(id);
        if (Set.of("PREPARED", "DISPATCHED").contains(a.getPhase())) {
            a.setPhase("UNKNOWN");
            a.setUpdatedAt(Instant.now());
        }
    }

    @Transactional
    public void acknowledged(String id) {
        var a = locked(id);
        a.setPhase("ACKNOWLEDGED");
        a.setUpdatedAt(Instant.now());
    }

    @Transactional
    public void superseded(String id) {
        var a = locked(id);
        if (!a.isMutationCompleted() && !"RESULT_OBSERVED".equals(a.getPhase()))
            throw new IllegalStateException("UNCERTAIN_IDENTITY_ATTEMPT_CANNOT_BE_SUPERSEDED");
        a.setPhase("SUPERSEDED");
        a.setUpdatedAt(Instant.now());
    }

    @Transactional(readOnly = true)
    public Evidence get(String id) {
        return view(rows.findById(id).orElseThrow());
    }

    @Transactional(readOnly = true)
    public List<Evidence> recoverable() {
        return rows.findByPhaseInOrderByUpdatedAtAsc(List.of("PROVIDER_COMPLETED", "RESULT_OBSERVED"),
                PageRequest.of(0, 50)).stream().map(this::view).toList();
    }

    private NativeIdentityAttempt locked(String id) {
        return rows.lock(id).orElseThrow();
    }

    private Evidence view(NativeIdentityAttempt a) {
        return new Evidence(a.getOperationId(), a.getKeycloakUserId(), a.getSourceRevision(), a.getLeaseToken(),
                a.isRoleRequired(), a.getPhase(), a.isMutationCompleted(), a.getObservedPresent());
    }

    // Constructor tường minh thay @RequiredArgsConstructor của Lombok.
    public NativeIdentityAttempts(NativeIdentityAttemptRepository rows) {
        this.rows = rows;
    }

}
