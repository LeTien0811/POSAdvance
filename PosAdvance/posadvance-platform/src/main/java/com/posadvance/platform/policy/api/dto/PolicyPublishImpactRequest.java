package com.posadvance.platform.policy.api.dto;

/** The comparison carries candidate/context/sample facts. Structural impact is scoped and paginated. */
public record PolicyPublishImpactRequest(PolicyComparisonRequest comparison, int page, int size) { }
