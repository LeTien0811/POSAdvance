package com.posadvance.platform.policy.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

/**
 * Request DTO cho việc xuất bản (Publish) một PolicyVersion đã được APPROVED.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyPublicationRequest {

    @NotNull(message = "expectedRevision không được để trống")
    private Long expectedRevision;

    @NotBlank(message = "expectedContentHash không được để trống")
    private String expectedContentHash;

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
}
