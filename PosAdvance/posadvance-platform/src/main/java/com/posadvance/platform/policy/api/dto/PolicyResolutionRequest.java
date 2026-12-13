package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyResolutionMode;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Server-to-server Java contract, not an HTTP DTO. The calling domain must authorize
 * domainOperation and derive classification/requirements from authoritative facts.
 * A null requiredRuleTypeCodes means every requested rule is required. Explicitly
 * optional rules must be justified by the calling domain, never by a client toggle.
 */
public record PolicyResolutionRequest(
        @NotEmpty @Size(max = 50) Set<@NotBlank String> ruleTypeCodes,
        String policyCode, String policyFamily,
        @NotBlank String domainOperation,
        @NotNull UUID merchantId, UUID storeId,
        String resourceClassification,
        @NotNull Instant effectiveAt,
        String currency, String unit,
        @NotNull PolicyResolutionMode resolutionMode,
        Set<String> requiredRuleTypeCodes,
        Set<String> requiredSystemRuleTypeCodes) {
    public PolicyResolutionRequest {
        ruleTypeCodes = ruleTypeCodes == null ? Set.of() : Set.copyOf(ruleTypeCodes);
        requiredRuleTypeCodes = requiredRuleTypeCodes == null ? ruleTypeCodes : Set.copyOf(requiredRuleTypeCodes);
        requiredSystemRuleTypeCodes = requiredSystemRuleTypeCodes == null ? Set.of() : Set.copyOf(requiredSystemRuleTypeCodes);
    }
}
