package com.posadvance.platform.policy.api.dto;

import jakarta.validation.constraints.*;

public record PolicyAssignmentActionRequest(
        @NotNull @PositiveOrZero Long expectedRevision,
        @NotBlank @Size(max = 2000) String reason) { }
