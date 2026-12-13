package com.posadvance.platform.policy.api.dto;

import com.posadvance.platform.policy.api.enums.PolicyBindingMode;
import java.util.UUID;

/** Scope here is the actual assignment target, not the Definition owner scope. */
public record PolicyResolutionLineage(
        String ruleTypeCode, UUID policyId, UUID assignmentId, Long assignmentRevision,
        String scope, PolicyBindingMode bindingMode, boolean selected, String reason) { }
