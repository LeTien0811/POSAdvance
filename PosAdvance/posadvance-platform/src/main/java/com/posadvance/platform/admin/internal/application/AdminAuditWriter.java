package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.internal.persistence.entity.AdminAuditEventEntity;
import com.posadvance.platform.admin.internal.persistence.repository.AdminAuditEventRepository;

import lombok.AllArgsConstructor;

import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.UUID;

@Component
@AllArgsConstructor
public class AdminAuditWriter {
    private final AdminAuditEventRepository repository;

    public void record(SystemAccessGuard.SystemActor actor, String event, String targetType, String targetId,
            String reason) {
        AdminAuditEventEntity e = new AdminAuditEventEntity();
        e.setId(UUID.randomUUID());
        e.setEventType(event);
        e.setActorUserId(actor.keycloakUserId());
        e.setActorMembershipId(actor.membershipId());
        e.setTargetType(targetType);
        e.setTargetId(targetId);
        e.setReason(reason);
        e.setCreatedAt(Instant.now());
        repository.save(e);
    }
}
