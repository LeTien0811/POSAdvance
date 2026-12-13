package com.posadvance.platform.store.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class StoreCreationEvidence {
    private static final Object KEY = StoreCreationEvidence.class;

    private StoreCreationEvidence() {}

    static void record(String storeId, String workingId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) throw denied();
        if (TransactionSynchronizationManager.getResource(KEY) instanceof Evidence existing) {
            existing.stores.put(storeId, workingId);
            return;
        }
        var evidence = new Evidence();
        evidence.stores.put(storeId, workingId);
        TransactionSynchronizationManager.bindResource(KEY, evidence);
        TransactionSynchronizationManager.registerSynchronization(evidence);
    }

    static void require(String storeId, String workingId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive() || workingId == null
                || !(TransactionSynchronizationManager.getResource(KEY) instanceof Evidence evidence)
                || !Objects.equals(workingId, evidence.stores.get(storeId))) throw denied();
    }

    private static BusinessException denied() {
        return new BusinessException("STORE_CREATION_EVIDENCE_REQUIRED", HttpStatus.FORBIDDEN);
    }

    private static final class Evidence implements TransactionSynchronization {
        private final Map<String, String> stores = new HashMap<>();

        @Override public void suspend() { TransactionSynchronizationManager.unbindResourceIfPossible(KEY); }
        @Override public void resume() { TransactionSynchronizationManager.bindResource(KEY, this); }
        @Override public void afterCompletion(int status) { TransactionSynchronizationManager.unbindResourceIfPossible(KEY); }
    }
}
