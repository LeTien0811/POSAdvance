package com.posadvance.platform.policy.api.dto;

public record PolicyEvaluationViolation(
        String ruleCode, String field, String message, String expectedCondition, String actualValue) { }
