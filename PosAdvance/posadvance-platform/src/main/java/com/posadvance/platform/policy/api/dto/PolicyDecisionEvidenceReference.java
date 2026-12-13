package com.posadvance.platform.policy.api.dto;

import jakarta.validation.constraints.*;

public record PolicyDecisionEvidenceReference(@NotBlank @Size(max = 64) String domainCode,
        @NotBlank @Size(max = 128) String documentId, @NotBlank @Size(max = 128) String evidenceId) { }
