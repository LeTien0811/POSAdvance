package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.List;

/**
 * Response biểu diễn Parameter Schema đầy đủ cho một RuleType tại một schemaVersion cụ thể.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ParameterSchemaResponse {

    @JsonProperty("ruleTypeCode")
    private String ruleTypeCode;

    @JsonProperty("schemaVersion")
    private int schemaVersion;

    @JsonProperty("parameters")
    private List<ParameterSpecResponse> parameters;

    public String getRuleTypeCode() {
        return ruleTypeCode;
    }

    public void setRuleTypeCode(String ruleTypeCode) {
        this.ruleTypeCode = ruleTypeCode;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public List<ParameterSpecResponse> getParameters() {
        return parameters;
    }

    public void setParameters(List<ParameterSpecResponse> parameters) {
        this.parameters = parameters;
    }
}
