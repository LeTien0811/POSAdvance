package com.posadvance.platform.policy.api.dto;

import java.time.Instant;
import java.util.UUID;

public record PolicyAuditEntryResponse(UUID auditEventId, UUID policyId, UUID versionId, UUID assignmentId,
        String action, UUID actorId, String actorReferenceType, String ownerScope, UUID ownerId,
        String reason, String beforeHash, String afterHash, Instant occurredAt,
        PolicyAuditChangeSummary beforeSummary, PolicyAuditChangeSummary afterSummary,
        RegulatoryProvenanceModels.SourceAuditDetails sourceProvenance) {
    /** Existing construction remains source compatible; old events have no structured source provenance. */
    public PolicyAuditEntryResponse(UUID auditEventId, UUID policyId, UUID versionId, UUID assignmentId,
            String action, UUID actorId, String actorReferenceType, String ownerScope, UUID ownerId,
            String reason, String beforeHash, String afterHash, Instant occurredAt,
            PolicyAuditChangeSummary beforeSummary, PolicyAuditChangeSummary afterSummary) {
        this(auditEventId, policyId, versionId, assignmentId, action, actorId, actorReferenceType, ownerScope, ownerId,
                reason, beforeHash, afterHash, occurredAt, beforeSummary, afterSummary, null);
    }
}
