package com.posadvance.platform.store.internal.service;

import com.posadvance.platform.store.api.dto.StoreAuditApi;
import com.posadvance.platform.store.internal.entity.StoreAudit;
import com.posadvance.platform.store.internal.repository.StoreAuditRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
class StoreAuditService implements StoreAuditApi {

    private final StoreAuditRepository audits;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(Entry entry) {

        StoreAudit audit = StoreAudit.builder()
                .storeId(entry.getStoreId())
                .merchantIdAtAction(entry.getMerchantIdAtAction())
                .actorDomain(entry.getActorDomain())
                .actorMembershipId(entry.getActorMembershipId())
                .action(entry.getAction())
                .resourceType(entry.getResourceType())
                .resourceId(entry.getResourceId())
                .beforeData(copyData(entry.getBeforeData()))
                .afterData(copyData(entry.getAfterData()))
                .reason(entry.getReason())
                .occurredAt(entry.getOccurredAt())
                .build();

        audits.save(audit);
    }

    private Map<String, Object> copyData(Map<String, Object> data) {
        if (data == null) {
            return null;
        }

        return new LinkedHashMap<>(data);
    }
}