package com.posadvance.platform.store.api.dto;

import java.time.Instant;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;

/** Transactional compatibility for existing native staff audit records. */
public interface StoreAuditApi {
    void append(Entry entry);

    @Getter
    @Setter
    class Entry {
        private String storeId;
        private String merchantIdAtAction;
        private String actorDomain;
        private String actorMembershipId;
        private String action;
        private String resourceType;
        private String resourceId;
        private Map<String, Object> beforeData;
        private Map<String, Object> afterData;
        private String reason;
        private Instant occurredAt;
    }
}
