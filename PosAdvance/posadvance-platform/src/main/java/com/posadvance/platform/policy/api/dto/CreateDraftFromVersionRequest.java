package com.posadvance.platform.policy.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateDraftFromVersionRequest {

    @NotNull(message = "sourceVersionId không được để trống")
    private UUID sourceVersionId;

    private String reason;

    @Valid
    private List<ParameterDraftInput> parameterOverrides;

    public UUID getSourceVersionId() {
        return sourceVersionId;
    }

    public void setSourceVersionId(UUID sourceVersionId) {
        this.sourceVersionId = sourceVersionId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public List<ParameterDraftInput> getParameterOverrides() {
        return parameterOverrides;
    }

    public void setParameterOverrides(List<ParameterDraftInput> parameterOverrides) {
        this.parameterOverrides = parameterOverrides;
    }
}
