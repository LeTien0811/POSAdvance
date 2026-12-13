package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * Kết quả kiểm tra lịch hiệu lực Baseline / Temporary của một PolicyVersion (PM-07).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyVersionScheduleValidationResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("valid")
    private boolean valid;

    @JsonProperty("versionKind")
    private String versionKind; // "BASELINE" hoặc "TEMPORARY"

    @JsonProperty("violations")
    @Builder.Default
    private List<String> violations = Collections.emptyList();

    @JsonProperty("warnings")
    @Builder.Default
    private List<String> warnings = Collections.emptyList();

    public static PolicyVersionScheduleValidationResult valid(String versionKind) {
        return PolicyVersionScheduleValidationResult.builder()
                .valid(true)
                .versionKind(versionKind)
                .violations(Collections.emptyList())
                .warnings(Collections.emptyList())
                .build();
    }

    public static PolicyVersionScheduleValidationResult invalid(String versionKind, List<String> violations) {
        return PolicyVersionScheduleValidationResult.builder()
                .valid(false)
                .versionKind(versionKind)
                .violations(violations != null ? Collections.unmodifiableList(violations) : Collections.emptyList())
                .warnings(Collections.emptyList())
                .build();
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public String getVersionKind() {
        return versionKind;
    }

    public void setVersionKind(String versionKind) {
        this.versionKind = versionKind;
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
