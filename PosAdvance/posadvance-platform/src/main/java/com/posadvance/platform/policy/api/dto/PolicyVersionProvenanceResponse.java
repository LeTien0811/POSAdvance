package com.posadvance.platform.policy.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PolicyVersionProvenanceResponse(UUID policyId, UUID versionId, int versionNo, String status,
        UUID sourcePolicyId, UUID basedOnSourceVersionId, int parameterSchemaVersion, String formulaCode, Integer formulaVersion,
        String storedContentHash, String computedContentHash, String contentHashStatus, String approvalHashStatus,
        long publicationAuditCount, boolean sourceReferencePresent, String sourceReferenceFingerprint,
        String sourceReferenceReviewStatus, Instant effectiveFrom, Instant effectiveTo,
        List<PolicyApprovalTraceResponse> approvalHistory, boolean approvalHistoryTruncated) {
    public PolicyVersionProvenanceResponse { approvalHistory = List.copyOf(approvalHistory); }
}
