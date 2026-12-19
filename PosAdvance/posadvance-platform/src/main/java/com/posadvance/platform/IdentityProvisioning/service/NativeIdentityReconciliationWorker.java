package com.posadvance.platform.IdentityProvisioning.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.*;

@Component
@RequiredArgsConstructor
@EnableScheduling
@ConditionalOnProperty(prefix = "identity.native-store", name = { "enabled",
        "reconciliation.enabled" }, havingValue = "true")
class NativeIdentityReconciliationWorker {
    private final NativeStoreIdentityReconciler reconciler;
    private final NativeIdentitySourceClient source;

    @Scheduled(fixedDelayString = "${identity.native-store.reconciliation-delay-ms:30000}")
    public void reconcile() {
        reconciler.recoverCompleted();
        for (var candidate : source.candidates()) {
            try {
                reconciler.reconcile(candidate.keycloakUserId());
            } catch (RuntimeException ignored) {
                /*
                 * Source remains pending/leased/UNKNOWN. No fake acknowledgement or blind
                 * mutation retry.
                 */}
        }
    }

    // Constructor tường minh thay @RequiredArgsConstructor của Lombok.
     NativeIdentityReconciliationWorker(NativeStoreIdentityReconciler reconciler, NativeIdentitySourceClient source) {
        this.reconciler = reconciler;
        this.source = source;
    }

}
