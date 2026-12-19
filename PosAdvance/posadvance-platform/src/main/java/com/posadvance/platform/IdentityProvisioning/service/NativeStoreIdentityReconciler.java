package com.posadvance.platform.IdentityProvisioning.service;

import lombok.RequiredArgsConstructor;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.posadvance.platform.IdentityProvisioning.dto.NativeIdentitySourceContracts.*;

/**
 * Source lease freezes native Membership transitions before any provider
 * mutation. No DB transaction spans I/O.
 */
@Service
@RequiredArgsConstructor
public class NativeStoreIdentityReconciler {
    private final NativeIdentitySourceClient source;
    private final NativeIdentityAttempts attempts;
    private final KeycloakIdentityClientService keycloak;

    public void reconcile(String user) {
        noTransaction();
        UUID.fromString(user);
        if (!keycloak.realmRoleConfigured("STORE_STAFF"))
            throw new IllegalStateException("STORE_STAFF_REALM_ROLE_NOT_CONFIGURED");
        var lease = source.claim(user);
        if (!user.equals(lease.keycloakUserId()) || lease.revision() < 1 || lease.token() == null
                || lease.token().isBlank() || !"CLAIMED".equals(lease.phase()))
            throw new IllegalStateException("IDENTITY_SOURCE_LEASE_MISMATCH");
        var evidence = attempts.start(lease);
        var command = new Attempt(user, lease.revision(), lease.token());
        try {
            boolean present = keycloak.hasRole(user, "STORE_STAFF");
            if (present == lease.roleRequired()) {
                attempts.observed(evidence.operationId(), present);
                acknowledge(attempts.get(evidence.operationId()));
                return;
            }
            var dispatched = source.dispatch(command);
            if (!user.equals(dispatched.keycloakUserId()) || dispatched.revision() != lease.revision()
                    || !"DISPATCHED".equals(dispatched.state()))
                throw new IllegalStateException("IDENTITY_SOURCE_DISPATCH_MISMATCH");
            attempts.dispatched(evidence.operationId());
            // No retries after an ambiguous response. Source remains frozen until
            // completed-request evidence exists.
            keycloak.setNativeStoreStaff(user, lease.roleRequired());
            attempts.providerCompleted(evidence.operationId());
            present = keycloak.hasRole(user, "STORE_STAFF");
            attempts.observed(evidence.operationId(), present);
            acknowledge(attempts.get(evidence.operationId()));
        } catch (RuntimeException ex) {
            var latest = attempts.get(evidence.operationId());
            if (!latest.mutationCompleted() && !"RESULT_OBSERVED".equals(latest.phase())) {
                attempts.unknown(evidence.operationId());
                try {
                    source.unknown(command);
                } catch (RuntimeException ignored) {
                    /* No success inferred; durable source dispatch/claim is retained. */}
            }
            throw new IllegalStateException("NATIVE_IDENTITY_RECONCILIATION_PENDING");
        }
    }

    public void recoverCompleted() {
        noTransaction();
        for (var evidence : attempts.recoverable()) {
            try {
                var current = source.state(evidence.user());
                if (!evidence.user().equals(current.keycloakUserId()))
                    throw new IllegalStateException("IDENTITY_SOURCE_STATE_MISMATCH");
                if (current.revision() > evidence.revision()) {
                    attempts.superseded(evidence.operationId());
                    continue;
                }
                if (current.revision() == evidence.revision() && current.synchronizedRevision() == evidence.revision()
                        && "IDLE".equals(current.phase())) {
                    attempts.acknowledged(evidence.operationId());
                    continue;
                }
                if ("PROVIDER_COMPLETED".equals(evidence.phase())) {
                    attempts.observed(evidence.operationId(), keycloak.hasRole(evidence.user(), "STORE_STAFF"));
                    evidence = attempts.get(evidence.operationId());
                }
                acknowledge(evidence);
            } catch (RuntimeException ignored) {
                /*
                 * Remains recoverable; uncertain provider requests are excluded from this path.
                 */}
        }
    }

    private void acknowledge(NativeIdentityAttempts.Evidence e) {
        if (e.observedPresent() == null || e.observedPresent() != e.required())
            throw new IllegalStateException("IDENTITY_RESULT_NOT_OBSERVED");
        var result = source.complete(new Completion(e.user(), e.revision(), e.token(), e.observedPresent(),
                e.mutationCompleted(), e.operationId()));
        if (!e.user().equals(result.keycloakUserId()) || !"SYNCHRONIZED".equals(result.state())
                || result.revision() != e.revision())
            throw new IllegalStateException("IDENTITY_ACKNOWLEDGEMENT_MISMATCH");
        attempts.acknowledged(e.operationId());
    }

    private void noTransaction() {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("IDENTITY_NETWORK_INSIDE_TRANSACTION_FORBIDDEN");
    }

    // Constructor tường minh thay @RequiredArgsConstructor của Lombok.
    public NativeStoreIdentityReconciler(NativeIdentitySourceClient source, NativeIdentityAttempts attempts, KeycloakIdentityClientService keycloak) {
        this.source = source;
        this.attempts = attempts;
        this.keycloak = keycloak;
    }

}
