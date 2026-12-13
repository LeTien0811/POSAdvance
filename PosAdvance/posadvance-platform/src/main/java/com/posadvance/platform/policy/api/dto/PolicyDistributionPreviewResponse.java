package com.posadvance.platform.policy.api.dto;

import java.util.List;
import java.util.UUID;

/** Diagnostics apply only to this preflight; Save repeats all checks under locks. */
public record PolicyDistributionPreviewResponse(
        UUID policyId, String preflightStatus, String impactSimulationStatus,
        int assignmentCount, List<UUID> eligibleVersionIds,
        List<String> diagnostics, List<String> warnings) { }
