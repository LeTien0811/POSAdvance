package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.util.List;
import java.util.UUID;

/**
 * Chi tiết kết quả kiểm tra tính hợp lệ của từng Candidate Rule trong tập quy tắc (PM-10 ValidateRuleSet).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RuleValidationDetail implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("ruleTypeCode")
    private String ruleTypeCode;

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("valid")
    private boolean valid;

    @JsonProperty("violations")
    private List<ValidationViolation> violations;

    @JsonProperty("warnings")
    private List<String> warnings;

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

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public List<ValidationViolation> getViolations() {
        return violations;
    }

    public void setViolations(List<ValidationViolation> violations) {
        this.violations = violations;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings;
    }
}
