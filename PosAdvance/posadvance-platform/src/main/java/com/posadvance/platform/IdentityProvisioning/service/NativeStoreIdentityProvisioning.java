package com.posadvance.platform.IdentityProvisioning.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import com.posadvance.platform.IdentityProvisioning.dto.*;
import com.posadvance.platform.IdentityProvisioning.enums.EventStatus;

import java.util.*;

@Service
@RequiredArgsConstructor
public class NativeStoreIdentityProvisioning {
    private final ProcessedIdentityService processed;
    private final KeycloakIdentityClientService keycloak;
    private final NativeStoreIdentityReconciler reconciler;

    public void process(EventEnvelope e, NativeStoreRoleAssignment p) {
        if (e == null || p == null || e.getEventId() == null || !e.getEventId().equals(p.eventId())
                || !"NATIVE_STORE_ROLE_ASSIGNMENT_REQUESTED".equals(e.getEventType())
                || !Objects.equals(e.getSchemaVersion(), 1) || !Objects.equals(e.getEventVersion(), 1)
                || !"STORE_SERVICE".equals(e.getSourceService()) || !"STORE_MEMBERSHIP".equals(e.getAggregateType())
                || !Objects.equals(e.getAggregateId(), p.membershipId()) || !"STORE".equals(p.membershipDomain())
                || !"STORE_STAFF".equals(p.role()) || !Objects.equals(e.getAggregateVersion(), p.membershipVersion())
                || p.membershipVersion() < 1 || p.membershipId() == null || p.storeId() == null
                || p.storeId().isBlank())
            throw new IllegalArgumentException("INVALID_NATIVE_STORE_ROLE_CONTRACT");
        UUID.fromString(p.keycloakUserId());
        if (processed.hasProcessedEvent(e.getEventId(), List.of(EventStatus.PROCESSED.getStatus())))
            return;
        // Missing role is configuration work, not provisioning success and not a
        // Merchant fallback.
        if (!keycloak.realmRoleConfigured("STORE_STAFF")) {
            processed.eventStatusBlockedConfiguration(e.getEventId());
            return;
        }
        processed.eventStatusProcessing(e.getEventId());
        try {
            reconciler.reconcile(p.keycloakUserId());
            processed.eventStatusProcessed(e.getEventId());
        } catch (RuntimeException ex) {
            processed.eventStatusFailed(e.getEventId(), "NATIVE_STORE_ROLE_PROVIDER_FAILURE");
            throw ex;
        }
    }

    public void processDesired(EventEnvelope e,
            com.posadvance.platform.IdentityProvisioning.dto.NativeIdentitySourceContracts.DesiredEvent p) {
        if (e == null || p == null || e.getEventId() == null || !e.getEventId().equals(p.eventId())
                || !"NATIVE_STORE_IDENTITY_DESIRED_STATE_CHANGED".equals(e.getEventType())
                || !Objects.equals(e.getEventVersion(), 1) || !Objects.equals(e.getSchemaVersion(), 1)
                || !"STORE_SERVICE".equals(e.getSourceService()) || !"STORE_IDENTITY".equals(e.getAggregateType())
                || !Objects.equals(e.getAggregateId(), p.keycloakUserId())
                || !Objects.equals(e.getAggregateVersion(), p.revision()) || p.revision() < 1
                || !"STORE_STAFF".equals(p.role()))
            throw new IllegalArgumentException("INVALID_NATIVE_IDENTITY_DESIRED_EVENT");
        UUID.fromString(p.keycloakUserId());
        if (processed.hasProcessedEvent(e.getEventId(), List.of(EventStatus.PROCESSED.getStatus())))
            return;
        if (!keycloak.realmRoleConfigured("STORE_STAFF")) {
            processed.eventStatusBlockedConfiguration(e.getEventId());
            return;
        }
        processed.eventStatusProcessing(e.getEventId());
        try {
            reconciler.reconcile(p.keycloakUserId());
            processed.eventStatusProcessed(e.getEventId());
        } catch (RuntimeException ex) {
            processed.eventStatusFailed(e.getEventId(), "NATIVE_IDENTITY_RECONCILIATION_PENDING");
            throw ex;
        }
    }

    // Constructor tường minh thay @RequiredArgsConstructor của Lombok.
    public NativeStoreIdentityProvisioning(ProcessedIdentityService processed, KeycloakIdentityClientService keycloak, NativeStoreIdentityReconciler reconciler) {
        this.processed = processed;
        this.keycloak = keycloak;
        this.reconciler = reconciler;
    }

}
