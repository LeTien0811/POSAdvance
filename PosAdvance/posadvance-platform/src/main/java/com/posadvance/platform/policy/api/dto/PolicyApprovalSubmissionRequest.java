package com.posadvance.platform.policy.api.dto;

import jakarta.validation.constraints.NotNull;
import lombok.*;

/**
 * Request DTO gửi duyệt PolicyVersion (Submit for Approval).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyApprovalSubmissionRequest {

    @NotNull(message = "expectedRevision không được để trống")
    private Long expectedRevision;

    private String reason;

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
}
