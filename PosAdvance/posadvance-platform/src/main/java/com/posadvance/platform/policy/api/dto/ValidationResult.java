package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả validation cấu hình quy tắc và tham số.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ValidationResult {

    @JsonProperty("valid")
    private boolean valid;

    @JsonProperty("violations")
    @Builder.Default
    private List<ValidationViolation> violations = new ArrayList<>();

    @JsonProperty("normalizedParameters")
    @Builder.Default
    private List<ParameterDraftInput> normalizedParameters = new ArrayList<>();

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

    public List<ParameterDraftInput> getNormalizedParameters() {
        return normalizedParameters;
    }

    public void setNormalizedParameters(List<ParameterDraftInput> normalizedParameters) {
        this.normalizedParameters = normalizedParameters;
    }

    public static ValidationResult valid(List<ParameterDraftInput> normalized) {
        return ValidationResult.builder()
                .valid(true)
                .violations(new ArrayList<>())
                .normalizedParameters(normalized != null ? normalized : new ArrayList<>())
                .build();
    }

    public static ValidationResult invalid(List<ValidationViolation> violations) {
        return ValidationResult.builder()
                .valid(false)
                .violations(violations != null ? violations : new ArrayList<>())
                .normalizedParameters(new ArrayList<>())
                .build();
    }
}
