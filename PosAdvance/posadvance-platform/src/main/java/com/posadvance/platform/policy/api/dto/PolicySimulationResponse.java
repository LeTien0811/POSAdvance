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
 * Kết quả mô phỏng quy tắc candidate (PM-10 SimulatePolicy).
 * Đánh dấu rõ ràng là DRY_RUN SIMULATION.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicySimulationResponse implements Serializable {

    private PolicySimulationEvidence snapshotEvidence;
    private List<PolicyAtomicEvaluationResult> constraintResults;

    private static final long serialVersionUID = 1L;

    @JsonProperty("simulationStatus")
    private String simulationStatus; // "SIMULATION_SUCCESS", "SIMULATION_UNRESOLVED", "VALIDATION_FAILED", "UNSUPPORTED_FORMULA"

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("candidateVersionId")
    private UUID candidateVersionId;

    @JsonProperty("versionNo")
    private int versionNo;

    @JsonProperty("simulatedDecision")
    private PolicyEvaluationDecision simulatedDecision; // ALLOW, DENY, UNRESOLVED

    @JsonProperty("calculatedValues")
    private Map<String, BigDecimal> calculatedValues;

    @JsonProperty("violations")
    private List<PolicyEvaluationViolation> violations;

    @JsonProperty("warnings")
    private List<String> warnings;

    @JsonProperty("formulaCode")
    private String formulaCode;

    @JsonProperty("formulaVersion")
    private Integer formulaVersion;

    @JsonProperty("dryRun")
    @Builder.Default
    private boolean dryRun = true;

    public String getSimulationStatus() {
        return simulationStatus;
    }

    public void setSimulationStatus(String simulationStatus) {
        this.simulationStatus = simulationStatus;
    }

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public UUID getCandidateVersionId() {
        return candidateVersionId;
    }

    public void setCandidateVersionId(UUID candidateVersionId) {
        this.candidateVersionId = candidateVersionId;
    }

    public int getVersionNo() {
        return versionNo;
    }

    public void setVersionNo(int versionNo) {
        this.versionNo = versionNo;
    }

    public PolicyEvaluationDecision getSimulatedDecision() {
        return simulatedDecision;
    }

    public void setSimulatedDecision(PolicyEvaluationDecision simulatedDecision) {
        this.simulatedDecision = simulatedDecision;
    }

    public Map<String, BigDecimal> getCalculatedValues() {
        return calculatedValues;
    }

    public void setCalculatedValues(Map<String, BigDecimal> calculatedValues) {
        this.calculatedValues = calculatedValues;
    }

    public List<PolicyEvaluationViolation> getViolations() {
        return violations;
    }

    public void setViolations(List<PolicyEvaluationViolation> violations) {
        this.violations = violations;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings;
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

    public boolean isDryRun() {
        return dryRun;
    }

    public void setDryRun(boolean dryRun) {
        this.dryRun = dryRun;
    }
}
