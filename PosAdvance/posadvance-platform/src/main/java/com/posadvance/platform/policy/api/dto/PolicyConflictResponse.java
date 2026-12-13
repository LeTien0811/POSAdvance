package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả kiểm tra xung đột chính sách.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyConflictResponse {

    @JsonProperty("hasConflict")
    private boolean hasConflict;

    @JsonProperty("conflicts")
    @Builder.Default
    private List<String> conflicts = new ArrayList<>();

    @JsonProperty("warnings")
    @Builder.Default
    private List<String> warnings = new ArrayList<>();

    public boolean isHasConflict() {
        return hasConflict;
    }

    public void setHasConflict(boolean hasConflict) {
        this.hasConflict = hasConflict;
    }

    public List<String> getConflicts() {
        return conflicts;
    }

    public void setConflicts(List<String> conflicts) {
        this.conflicts = conflicts;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings;
    }

    public static PolicyConflictResponse noConflict() {
        return PolicyConflictResponse.builder()
                .hasConflict(false)
                .conflicts(new ArrayList<>())
                .warnings(new ArrayList<>())
                .build();
    }
}
