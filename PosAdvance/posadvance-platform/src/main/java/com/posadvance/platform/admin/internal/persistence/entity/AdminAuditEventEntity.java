package com.posadvance.platform.admin.internal.persistence.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@Setter
@Table(name = "admin_audit_event", schema = "admin_schema")
public class AdminAuditEventEntity {
    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;
    @Column(name = "event_type", nullable = false, length = 96, updatable = false)
    private String eventType;
    @Column(name = "actor_user_id", nullable = false, length = 128, updatable = false)
    private String actorUserId;
    @Column(name = "actor_membership_id", nullable = false, updatable = false)
    private UUID actorMembershipId;
    @Column(name = "target_type", nullable = false, length = 64, updatable = false)
    private String targetType;
    @Column(name = "target_id", nullable = false, length = 128, updatable = false)
    private String targetId;
    @Column(name = "reason", length = 500, updatable = false)
    private String reason;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
