package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyBindingMode;
import jakarta.validation.constraints.*;
import java.util.UUID;

public record ChangePolicyAssignmentBindingRequest(
        @NotNull @PositiveOrZero Long expectedRevision,
        @NotNull PolicyBindingMode bindingMode,
        UUID pinnedVersionId,
        @NotBlank @Size(max = 2000) String reason) { }
