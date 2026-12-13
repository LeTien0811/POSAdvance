package com.posadvance.platform.policy.api.dto;

public record PolicyResolutionDiagnostic(String code, String ruleTypeCode, String severity, String message) { }
