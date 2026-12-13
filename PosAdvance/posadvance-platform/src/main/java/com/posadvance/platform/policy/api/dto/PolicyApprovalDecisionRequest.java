package com.posadvance.platform.policy.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

/**
 * Request DTO cho quyết định phê duyệt (Approve) hoặc từ chối (Reject) PolicyVersion.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyApprovalDecisionRequest {

    @NotNull(message = "expectedRevision không được để trống")
    private Long expectedRevision;

    @NotBlank(message = "expectedContentHash không được để trống")
    private String expectedContentHash;

    private String reason;

    public Long getExpectedRevision() {
        return expectedRevision;
    }

    public void setExpectedRevision(Long expectedRevision) {
        this.expectedRevision = expectedRevision;
    }

    public String getExpectedContentHash() {
        return expectedContentHash;
    }

    public void setExpectedContentHash(String expectedContentHash) {
        this.expectedContentHash = expectedContentHash;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
