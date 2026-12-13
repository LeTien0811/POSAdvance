package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.posadvance.platform.policy.api.enums.PolicyEvaluationDecision;
import lombok.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kết quả so sánh giữa phiên bản hiện hành và candidate version trên cùng bộ dữ liệu mẫu (PM-10 CompareEvaluations).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyComparisonResponse implements Serializable {

    private String comparisonStatus;
    private PolicySimulationEvidence currentEvidence;
    private PolicySimulationEvidence candidateEvidence;
    private List<PolicyAtomicEvaluationResult> currentResults;
    private List<PolicyAtomicEvaluationResult> candidateResults;

    private static final long serialVersionUID = 1L;

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("currentVersionId")
    private UUID currentVersionId;

    @JsonProperty("currentVersionNo")
    private Integer currentVersionNo;

    @JsonProperty("candidateVersionId")
    private UUID candidateVersionId;

    @JsonProperty("candidateVersionNo")
    private Integer candidateVersionNo;

    @JsonProperty("currentDecision")
    private PolicyEvaluationDecision currentDecision;

    @JsonProperty("candidateDecision")
    private PolicyEvaluationDecision candidateDecision;

    @JsonProperty("currentCalculatedValues")
    private Map<String, BigDecimal> currentCalculatedValues;

    @JsonProperty("candidateCalculatedValues")
    private Map<String, BigDecimal> candidateCalculatedValues;

    @JsonProperty("parameterDifferences")
    private List<ParameterDifference> parameterDifferences;

    @JsonProperty("currentViolations")
    private List<PolicyEvaluationViolation> currentViolations;

    @JsonProperty("candidateViolations")
    private List<PolicyEvaluationViolation> candidateViolations;

    @JsonProperty("warnings")
    private List<String> warnings;

    @JsonProperty("dryRun")
    @Builder.Default
    private boolean dryRun = true;

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public UUID getCurrentVersionId() {
        return currentVersionId;
    }

    public void setCurrentVersionId(UUID currentVersionId) {
        this.currentVersionId = currentVersionId;
    }

    public Integer getCurrentVersionNo() {
        return currentVersionNo;
    }

    public void setCurrentVersionNo(Integer currentVersionNo) {
        this.currentVersionNo = currentVersionNo;
    }

    public UUID getCandidateVersionId() {
        return candidateVersionId;
    }

    public void setCandidateVersionId(UUID candidateVersionId) {
        this.candidateVersionId = candidateVersionId;
    }

    public Integer getCandidateVersionNo() {
        return candidateVersionNo;
    }

    public void setCandidateVersionNo(Integer candidateVersionNo) {
        this.candidateVersionNo = candidateVersionNo;
    }

    public PolicyEvaluationDecision getCurrentDecision() {
        return currentDecision;
    }

    public void setCurrentDecision(PolicyEvaluationDecision currentDecision) {
        this.currentDecision = currentDecision;
    }

    public PolicyEvaluationDecision getCandidateDecision() {
        return candidateDecision;
    }

    public void setCandidateDecision(PolicyEvaluationDecision candidateDecision) {
        this.candidateDecision = candidateDecision;
    }

    public Map<String, BigDecimal> getCurrentCalculatedValues() {
        return currentCalculatedValues;
    }

    public void setCurrentCalculatedValues(Map<String, BigDecimal> currentCalculatedValues) {
        this.currentCalculatedValues = currentCalculatedValues;
    }

    public Map<String, BigDecimal> getCandidateCalculatedValues() {
        return candidateCalculatedValues;
    }

    public void setCandidateCalculatedValues(Map<String, BigDecimal> candidateCalculatedValues) {
        this.candidateCalculatedValues = candidateCalculatedValues;
    }

    public List<ParameterDifference> getParameterDifferences() {
        return parameterDifferences;
    }

    public void setParameterDifferences(List<ParameterDifference> parameterDifferences) {
        this.parameterDifferences = parameterDifferences;
    }

    public List<PolicyEvaluationViolation> getCurrentViolations() {
        return currentViolations;
    }

    public void setCurrentViolations(List<PolicyEvaluationViolation> currentViolations) {
        this.currentViolations = currentViolations;
    }

    public List<PolicyEvaluationViolation> getCandidateViolations() {
        return candidateViolations;
    }

    public void setCandidateViolations(List<PolicyEvaluationViolation> candidateViolations) {
        this.candidateViolations = candidateViolations;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    public void setDryRun(boolean dryRun) {
        this.dryRun = dryRun;
    }
}
