package com.posadvance.platform.policy.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record PreviewPolicyDistributionRequest(
        @NotNull UUID policyId, @NotNull @Valid CreatePolicyAssignmentRequest assignment) { }
