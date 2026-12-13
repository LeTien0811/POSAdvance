package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.*;
import org.springframework.data.domain.Page;
import java.time.Instant;
import java.util.*;

/** PM-12 read/preflight contracts. No lifecycle mutations are implied by a returned plan. */
public final class PolicyGovernanceModels {
    private PolicyGovernanceModels() { }
    public enum ImpactAction { PUBLISH_CANDIDATE, TEMPORARY_EXPIRY, RETIRE_VERSION, SUSPEND_VERSION }

    public record ConsumerQuery(UUID policyId, UUID versionId, UUID storeId, Instant effectiveAt,
            boolean activeOnly, String historicalDomain, int page, int size, String currency, String unit) { }

    public record AssignmentConsumer(UUID assignmentId, long revision, UUID merchantId, PolicyTargetScope targetScope,
            UUID storeId, PolicyBindingMode bindingMode, UUID pinnedVersionId, PolicyAssignmentStatus status,
            Instant effectiveFrom, Instant effectiveTo, UUID selectedVersionId, String eligibility) { }

    public record ConsumerImpact(UUID policyId, UUID requestedVersionId, UUID contextStoreId, Instant effectiveAt,
            Page<AssignmentConsumer> assignments, Long affectedStoreCount, PolicyResolutionStatus resolutionStatus,
            List<PolicyResolutionDiagnostic> diagnostics, PolicyAffectedConsumersResponse historicalConsumers,
            List<String> warnings) {
        public ConsumerImpact { diagnostics = List.copyOf(diagnostics); warnings = List.copyOf(warnings); }
    }

    public record VersionReference(UUID policyId, UUID versionId, int versionNo, long revision,
            PolicyLifecycleStatus status, String contentHash, int schemaVersion, String formulaCode,
            Integer formulaVersion, Instant effectiveFrom, Instant effectiveTo) { }

    public record ImpactRequest(ImpactAction action, UUID policyId, UUID sourceVersionId, UUID storeId,
            Instant effectiveAt, boolean activeOnly, String historicalDomain, int page, int size,
            PolicyPublishImpactRequest publishPreview, String currency, String unit) { }

    public record ImpactResponse(String status, boolean dryRun, ImpactAction action, VersionReference requestedSource,
            ConsumerImpact consumers, PolicyPublishImpactResponse publishPreview, boolean sourceMatchesBehavioralComparison,
            List<String> blockers, List<String> warnings) {
        public ImpactResponse { blockers = List.copyOf(blockers); warnings = List.copyOf(warnings); }
    }

    public record ReplacementRequest(UUID policyId, UUID sourceVersionId, UUID candidateVersionId,
            Long expectedSourceRevision, Long expectedCandidateRevision, String expectedCandidateContentHash,
            PolicyPublishImpactRequest preview) { }

    public record ReplacementPlan(String status, String mode, boolean executed, VersionReference source,
            VersionReference candidate, PolicyPublishImpactResponse preview, List<String> blockers,
            List<String> requiredSteps, List<String> warnings) {
        public ReplacementPlan {
            blockers = List.copyOf(blockers); requiredSteps = List.copyOf(requiredSteps); warnings = List.copyOf(warnings);
        }
    }

    public record VersionControlReadiness(VersionReference version, boolean suspensionSupported,
            boolean retirementSupported, boolean runtimeInvalidationVerified, List<String> suspensionBlockers,
            List<String> retirementBlockers, List<String> warnings) {
        public VersionControlReadiness {
            suspensionBlockers = List.copyOf(suspensionBlockers); retirementBlockers = List.copyOf(retirementBlockers);
            warnings = List.copyOf(warnings);
        }
    }
}
