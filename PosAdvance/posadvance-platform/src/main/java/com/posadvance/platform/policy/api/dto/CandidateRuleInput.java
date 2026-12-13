package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.posadvance.platform.policy.api.enums.PolicyKind;
import com.posadvance.platform.policy.api.enums.PolicyMergeStrategy;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.io.Serializable;
import java.util.List;
import java.util.UUID;

/**
 * Định nghĩa cấu hình một quy tắc candidate trong một tập quy tắc (PM-10 ValidateRuleSet).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CandidateRuleInput implements Serializable {

    /** PM-10 evaluates persisted candidate rows, never client-owned metadata/parameters. */
    @JsonProperty("candidateVersionId")
    private UUID candidateVersionId;

    private static final long serialVersionUID = 1L;

    @NotBlank(message = "ruleTypeCode không được để trống")
    @JsonProperty("ruleTypeCode")
    private String ruleTypeCode;

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("policyKind")
    private PolicyKind policyKind;

    @JsonProperty("mergeStrategy")
    private PolicyMergeStrategy mergeStrategy;

    @JsonProperty("schemaVersion")
    @Builder.Default
    private int schemaVersion = 1;

    @JsonProperty("formulaCode")
    private String formulaCode;

    @JsonProperty("formulaVersion")
    private Integer formulaVersion;

    @JsonProperty("parameters")
    private List<ParameterDraftInput> parameters;

    public String getRuleTypeCode() {
        return ruleTypeCode;
    }

    public void setRuleTypeCode(String ruleTypeCode) {
        this.ruleTypeCode = ruleTypeCode;
    }

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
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

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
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

    public List<ParameterDraftInput> getParameters() {
        return parameters;
    }

    public void setParameters(List<ParameterDraftInput> parameters) {
        this.parameters = parameters;
    }
}
