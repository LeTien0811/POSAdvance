package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyBindingMode;
import com.posadvance.platform.policy.api.enums.PolicyTargetScope;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record CreatePolicyAssignmentRequest(
        @NotNull PolicyTargetScope targetScope,
        @Size(max = 200) List<@NotNull UUID> targetStoreIds,
        @NotNull PolicyBindingMode bindingMode,
        UUID pinnedVersionId,
        @NotNull Instant effectiveFrom,
        Instant effectiveTo,
        @NotBlank @Size(max = 2000) String reason) { }
