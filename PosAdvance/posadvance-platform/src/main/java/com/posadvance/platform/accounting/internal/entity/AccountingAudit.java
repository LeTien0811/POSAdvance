package com.posadvance.platform.accounting.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "accounting_audits", schema = "accounting_schema")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountingAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false, length = 50)
    private String merchantId;

    @Column(name = "entity_type", nullable = false, length = 50)
    private String entityType;

    @Column(name = "entity_id", nullable = false, length = 100)
    private String entityId;

    @Column(name = "action", nullable = false, length = 50)
    private String action;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "old_state", columnDefinition = "jsonb")
    private String oldState;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "new_state", columnDefinition = "jsonb")
    private String newState;

    @Column(name = "actor_id", length = 100)
    private String actorId;

    @Column(name = "actor_role", length = 50)
    private String actorRole;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "timestamp", nullable = false, updatable = false)
    private OffsetDateTime timestamp;

    public AccountingAudit(String merchantId, String entityType, String entityId, 
                           String action, String oldState, String newState, 
                           String actorId, String actorRole, String reason) {
        this.merchantId = merchantId;
        this.entityType = entityType;
        this.entityId = entityId;
        this.action = action;
        this.oldState = oldState;
        this.newState = newState;
        this.actorId = actorId;
        this.actorRole = actorRole;
        this.reason = reason;
        this.timestamp = OffsetDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (timestamp == null) timestamp = OffsetDateTime.now();
    }
}
