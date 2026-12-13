package com.posadvance.platform.policy.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UpdateVersionDraftRequest {

    @NotNull(message = "expectedRevision không được để trống")
    private Long expectedRevision;

    private String reason;

    @Valid
    @NotNull(message = "parameters không được để trống")
    private List<ParameterDraftInput> parameters;

    public Long getExpectedRevision() {
        return expectedRevision;
    }

    public void setExpectedRevision(Long expectedRevision) {
        this.expectedRevision = expectedRevision;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public List<ParameterDraftInput> getParameters() {
        return parameters;
    }

    public void setParameters(List<ParameterDraftInput> parameters) {
        this.parameters = parameters;
    }
}
