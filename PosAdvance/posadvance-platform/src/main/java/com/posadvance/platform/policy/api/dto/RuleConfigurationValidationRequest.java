package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.posadvance.platform.policy.api.enums.PolicyKind;
import com.posadvance.platform.policy.api.enums.PolicyMergeStrategy;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.util.List;

/**
 * Request tiền kiểm tra (preflight validation) cấu hình của một quy tắc trước khi tạo hoặc cập nhật Draft.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RuleConfigurationValidationRequest {

    @NotBlank(message = "ruleTypeCode không được để trống")
    @JsonProperty("ruleTypeCode")
    private String ruleTypeCode;

    @JsonProperty("schemaVersion")
    private Integer schemaVersion;

    @JsonProperty("policyKind")
    private PolicyKind policyKind;

    @JsonProperty("mergeStrategy")
    private PolicyMergeStrategy mergeStrategy;

    @Valid
    @JsonProperty("parameters")
    private List<ParameterDraftInput> parameters;

    @JsonProperty("formulaCode")
    private String formulaCode;

    @JsonProperty("formulaVersion")
    private Integer formulaVersion;

    public String getRuleTypeCode() {
        return ruleTypeCode;
    }

    public void setRuleTypeCode(String ruleTypeCode) {
        this.ruleTypeCode = ruleTypeCode;
    }

    public Integer getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(Integer schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public PolicyKind getPolicyKind() {
        return policyKind;
    }

    public void setPolicyKind(PolicyKind policyKind) {
        this.policyKind = policyKind;
    }

    public PolicyMergeStrategy getMergeStrategy() {
        return mergeStrategy;
    }

    public void setMergeStrategy(PolicyMergeStrategy mergeStrategy) {
        this.mergeStrategy = mergeStrategy;
    }

    public List<ParameterDraftInput> getParameters() {
        return parameters;
    }

    public void setParameters(List<ParameterDraftInput> parameters) {
        this.parameters = parameters;
    }

    public String getFormulaCode() {
        return formulaCode;
    }

    public void setFormulaCode(String formulaCode) {
        this.formulaCode = formulaCode;
    }

    public Integer getFormulaVersion() {
        return formulaVersion;
    }

    public void setFormulaVersion(Integer formulaVersion) {
        this.formulaVersion = formulaVersion;
    }
}
