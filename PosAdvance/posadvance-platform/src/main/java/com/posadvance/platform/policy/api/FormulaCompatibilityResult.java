package com.posadvance.platform.policy.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Kết quả kiểm tra tính tương thích giữa FormulaKey, RuleTypeCode và ParameterSchemaVersion (PM-08 / PM-13).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormulaCompatibilityResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("compatible")
    private boolean compatible;

    @JsonProperty("violations")
    @Builder.Default
    private List<String> violations = Collections.emptyList();

    @JsonProperty("warnings")
    @Builder.Default
    private List<String> warnings = Collections.emptyList();

    public static FormulaCompatibilityResult compatible() {
        return FormulaCompatibilityResult.builder()
                .compatible(true)
                .violations(Collections.emptyList())
                .warnings(Collections.emptyList())
                .build();
    }

    public static FormulaCompatibilityResult incompatible(List<String> violations) {
        return FormulaCompatibilityResult.builder()
                .compatible(false)
                .violations(violations != null ? Collections.unmodifiableList(violations) : Collections.emptyList())
                .warnings(Collections.emptyList())
                .build();
    }

    public static FormulaCompatibilityResult of(List<String> violations, List<String> warnings) {
        boolean isComp = violations == null || violations.isEmpty();
        return FormulaCompatibilityResult.builder()
                .compatible(isComp)
                .violations(violations != null ? Collections.unmodifiableList(violations) : Collections.emptyList())
                .warnings(warnings != null ? Collections.unmodifiableList(warnings) : Collections.emptyList())
                .build();
    }

    public boolean isCompatible() {
        return compatible;
    }

    public void setCompatible(boolean compatible) {
        this.compatible = compatible;
    }

    public List<String> getViolations() {
        return violations;
    }

    public void setViolations(List<String> violations) {
        this.violations = violations != null ? Collections.unmodifiableList(violations) : Collections.emptyList();
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings != null ? Collections.unmodifiableList(warnings) : Collections.emptyList();
    }
}
