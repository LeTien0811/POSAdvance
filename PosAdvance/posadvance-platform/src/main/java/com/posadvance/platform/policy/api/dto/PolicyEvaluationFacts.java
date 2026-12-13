package com.posadvance.platform.policy.api.dto;

import java.math.BigDecimal;
import java.util.Map;

/** Runtime facts are separate from static policy parameters. */
public record PolicyEvaluationFacts(Map<String, BigDecimal> decimals, Map<String, Boolean> booleans, Map<String, String> texts) {
    public PolicyEvaluationFacts {
        decimals = decimals == null ? Map.of() : Map.copyOf(decimals);
        booleans = booleans == null ? Map.of() : Map.copyOf(booleans);
        texts = texts == null ? Map.of() : Map.copyOf(texts);
    }
}
