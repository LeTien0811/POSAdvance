package com.posadvance.platform.document.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import com.fasterxml.jackson.databind.JsonNode;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.posadvance.platform.document.internal.enums.AuditActorType;
import com.posadvance.platform.document.internal.enums.AuditResource;

@Entity
@Table(name = "document_audit", schema = "document_schema")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentAudit {
    @Id
    @Column(name = "audit_id", nullable = false, updatable = false)
    private String auditId;

    @Column(name = "merchant_id", updatable = false)
    private String merchantId;

    @Column(name = "store_id", updatable = false)
    private String storeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", nullable = false, updatable = false)
    private AuditResource resourceType;

    @Column(name = "resource_id", nullable = false, updatable = false)
    private String resourceId;

    @Column(name = "document_id", updatable = false)
    private String documentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_type", nullable = false, updatable = false)
    private AuditActorType actorType;

    @Column(name = "actor_membership_id", updatable = false)
    private String actorMembershipId;

    @Column(name = "actor_assignment_domain", updatable = false)
    private String actorAssignmentDomain;

    @Column(name = "actor_assignment_id", updatable = false)
    private String actorAssignmentId;

    @Column(name = "action", nullable = false, updatable = false)
    private String action;

    @Column(name = "reason", updatable = false, columnDefinition = "text")
    private String reason;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_ref", updatable = false, columnDefinition = "jsonb")
    private JsonNode beforeRef;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_ref", updatable = false, columnDefinition = "jsonb")
    private JsonNode afterRef;

    @Column(name = "approval_receipt_id", updatable = false)
    private String approvalReceiptId;

    @Column(name = "trace_id", updatable = false)
    private String traceId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;
}
