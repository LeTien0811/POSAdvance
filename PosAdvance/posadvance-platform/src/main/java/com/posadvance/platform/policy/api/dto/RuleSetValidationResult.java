package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.util.List;

/**
 * Kết quả kiểm tra một tập các Candidate Rules (PM-10 ValidateRuleSet).
 * Bao gồm kiểm tra từng quy tắc đơn lẻ và kiểm tra xung đột tổng hợp (Composition / Hierarchy Conflicts).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RuleSetValidationResult implements Serializable {

    private String validationStatus;

    private static final long serialVersionUID = 1L;

    @JsonProperty("valid")
    private boolean valid;

    @JsonProperty("ruleValidations")
    private List<RuleValidationDetail> ruleValidations;

    @JsonProperty("compositionConflicts")
    private List<String> compositionConflicts;

    @JsonProperty("warnings")
    private List<String> warnings;

    @JsonProperty("dryRun")
    @Builder.Default
    private boolean dryRun = true;

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public List<RuleValidationDetail> getRuleValidations() {
        return ruleValidations;
    }

    public void setRuleValidations(List<RuleValidationDetail> ruleValidations) {
        this.ruleValidations = ruleValidations;
    }

    public List<String> getCompositionConflicts() {
        return compositionConflicts;
    }

    public void setCompositionConflicts(List<String> compositionConflicts) {
        this.compositionConflicts = compositionConflicts;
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
