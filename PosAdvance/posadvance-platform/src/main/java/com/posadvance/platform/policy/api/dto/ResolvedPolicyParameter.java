package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;

/** Immutable typed row. False and zero are values, not missing parameters. */
public record ResolvedPolicyParameter(
        String parameterKey, BigDecimal valueDecimal, Boolean valueBoolean, String valueText, String valueUnit) {
    public ResolvedPolicyParameter {
        if (parameterKey == null || parameterKey.isBlank()
                || (valueDecimal == null ? 0 : 1) + (valueBoolean == null ? 0 : 1) + (valueText == null ? 0 : 1) != 1
                || (valueUnit != null && valueDecimal == null)) {
            throw new IllegalArgumentException("Invalid immutable typed policy parameter");
        }
    }

    @JsonProperty("valueType")
    public String valueType() {
        return valueDecimal != null ? "DECIMAL" : valueBoolean != null ? "BOOLEAN" : "TEXT";
    }
}
