package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.posadvance.platform.policy.internal.registry.PolicyParameterInput;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParameterDraftInput {

    @NotBlank(message = "parameterKey không được để trống")
    @JsonProperty("parameterKey")
    @JsonAlias({"key", "parameterKey"})
    private String parameterKey;

    @JsonProperty("valueDecimal")
    @JsonAlias({"decimalValue", "valueDecimal"})
    private BigDecimal valueDecimal;

    @JsonProperty("valueBoolean")
    @JsonAlias({"booleanValue", "valueBoolean"})
    private Boolean valueBoolean;

    @JsonProperty("valueText")
    @JsonAlias({"textValue", "valueText"})
    private String valueText;

    @JsonProperty("valueUnit")
    @JsonAlias({"unit", "valueUnit"})
    private String valueUnit;

    public String getParameterKey() {
        return parameterKey;
    }

    public void setParameterKey(String parameterKey) {
        this.parameterKey = parameterKey;
    }

    public BigDecimal getValueDecimal() {
        return valueDecimal;
    }

    public void setValueDecimal(BigDecimal valueDecimal) {
        this.valueDecimal = valueDecimal;
    }

    public Boolean getValueBoolean() {
        return valueBoolean;
    }

    public void setValueBoolean(Boolean valueBoolean) {
        this.valueBoolean = valueBoolean;
    }

    public String getValueText() {
        return valueText;
    }

    public void setValueText(String valueText) {
        this.valueText = valueText;
    }

    public String getValueUnit() {
        return valueUnit;
    }

    public void setValueUnit(String valueUnit) {
        this.valueUnit = valueUnit;
    }

    public PolicyParameterInput toRegistryInput() {
        return new PolicyParameterInput(parameterKey, valueDecimal, valueBoolean, valueText, valueUnit);
    }
}
