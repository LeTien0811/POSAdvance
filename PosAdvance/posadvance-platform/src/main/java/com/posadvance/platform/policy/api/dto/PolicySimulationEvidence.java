package com.posadvance.platform.policy.api.dto;

import java.time.Instant;
import java.util.UUID;
import com.posadvance.platform.policy.api.enums.PolicyEvaluationPurpose;

/** Simulation evidence only; never a LIVE origin proof or business decision authority. */
public record PolicySimulationEvidence(UUID policyId, UUID versionId, long revision, String lifecycleStatus,
        String storedContentHash, String computedContentHash, int schemaVersion, String formulaCode,
        Integer formulaVersion, Instant effectiveAt, PolicyEvaluationPurpose purpose, String sampleFactsHash, String simulationEvidenceHash) { }
