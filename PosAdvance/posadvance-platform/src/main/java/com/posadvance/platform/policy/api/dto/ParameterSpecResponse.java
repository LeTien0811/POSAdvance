package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Đặc tả chi tiết cho từng tham số trong Parameter Schema của một RuleType.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParameterSpecResponse {

    @JsonProperty("parameterKey")
    private String parameterKey;

    @JsonProperty("type")
    private String type; // DECIMAL, BOOLEAN, TEXT

    @JsonProperty("unit")
    private String unit;

    @JsonProperty("required")
    private boolean required;

    @JsonProperty("minimum")
    private BigDecimal minimum;

    @JsonProperty("maximum")
    private BigDecimal maximum;

    @JsonProperty("allowedValues")
    private Set<String> allowedValues;

    @JsonProperty("description")
    private String description;

    public String getParameterKey() {
        return parameterKey;
    }

    public void setParameterKey(String parameterKey) {
        this.parameterKey = parameterKey;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public boolean isRequired() {
        return required;
    }

    public void setRequired(boolean required) {
        this.required = required;
    }

    public BigDecimal getMinimum() {
        return minimum;
    }

    public void setMinimum(BigDecimal minimum) {
        this.minimum = minimum;
    }

    public BigDecimal getMaximum() {
        return maximum;
    }

    public void setMaximum(BigDecimal maximum) {
        this.maximum = maximum;
    }

    public Set<String> getAllowedValues() {
        return allowedValues;
    }

    public void setAllowedValues(Set<String> allowedValues) {
        this.allowedValues = allowedValues;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
