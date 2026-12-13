package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.*;
import java.time.Instant;
import java.util.*;

public record PolicyPublishImpactResponse(String status, boolean dryRun, PolicyComparisonResponse comparison,
        PolicyVersionScheduleValidationResult schedule, List<AssignmentImpact> assignments, long totalAssignments,
        int page, int size, List<String> warnings) {
    public PolicyPublishImpactResponse { assignments = List.copyOf(assignments); warnings = List.copyOf(warnings); }
    public record AssignmentImpact(UUID assignmentId, long revision, PolicyTargetScope targetScope, UUID storeId,
            PolicyBindingMode bindingMode, UUID pinnedVersionId, PolicyAssignmentStatus status,
            Instant effectiveFrom, Instant effectiveTo, String projectedEffect) { }
}
