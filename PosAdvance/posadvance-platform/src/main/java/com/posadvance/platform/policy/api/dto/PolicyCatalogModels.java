package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/** Read models only. Window state is derived, never a persisted lifecycle status. */
public final class PolicyCatalogModels {
    private PolicyCatalogModels() { }

    public record Search(String policyCode, String ruleTypeCode, String domainTag, String policyFamily,
            PolicyOwnerScope ownerScope, UUID ownerId, PolicyKind policyKind, PolicyLifecycleStatus lifecycleStatus,
            Instant effectiveAt, String formulaCode, PolicyTargetScope assignmentTargetScope, UUID storeId,
            Boolean onlyOverrides, String overrideType, int page, int size, String sort, String direction) { }

    public record EffectiveQuery(Set<String> ruleTypeCodes, UUID storeId, Instant effectiveAt, String currency, String unit) {
        public EffectiveQuery { ruleTypeCodes = ruleTypeCodes == null ? Set.of() : Set.copyOf(ruleTypeCodes); }
    }

    public record EffectiveSelection(UUID versionId, Integer versionNo, String versionKind, String status) { }

    public record Definition(UUID policyId, String policyCode, String ruleTypeCode, PolicyKind policyKind,
            PolicyMergeStrategy mergeStrategy, PolicyOwnerScope ownerScope, UUID ownerId, boolean mandatory,
            Instant createdAt, Instant effectiveAt, EffectiveSelection effectiveVersion) { }

    public record ParameterSchema(String key, String type, String unit, boolean required, BigDecimal minimum,
            BigDecimal maximum, Set<String> allowedValues, String description) {
        public ParameterSchema { allowedValues = Set.copyOf(allowedValues); }
    }

    public record Version(UUID versionId, UUID policyId, int versionNo, long revision, PolicyLifecycleStatus status,
            String versionKind, String windowState, Instant effectiveFrom, Instant effectiveTo, String contentHash,
            int parameterSchemaVersion, String formulaCode, Integer formulaVersion, Instant approvedAt,
            Instant publishedAt, boolean sourceReferencePresent, String schemaStatus,
            List<ResolvedPolicyParameter> parameters, List<ParameterSchema> schema) {
        public Version { parameters = List.copyOf(parameters); schema = List.copyOf(schema); }
    }

    public record Detail(Definition definition, Version version) { }

    /** Candidate lineage and selected snapshots are exactly PM-09's result, including UNRESOLVED. */
    public record Lineage(PolicyResolutionStatus resolutionStatus, List<PolicyResolutionLineage> candidates,
            List<ResolvedPolicySnapshot> selectedPolicies, List<PolicyResolutionDiagnostic> diagnostics, Instant resolvedAt) {
        public Lineage {
            candidates = List.copyOf(candidates); selectedPolicies = List.copyOf(selectedPolicies);
            diagnostics = List.copyOf(diagnostics);
        }
    }
}
