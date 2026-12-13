package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.posadvance.platform.policy.api.enums.PolicyKind;
import com.posadvance.platform.policy.api.enums.PolicyMergeStrategy;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request kiểm tra xung đột chính sách trước khi lưu, gửi duyệt hoặc xuất bản.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyConflictCheckRequest {

    @JsonProperty("policyId")
    private UUID policyId;

    @JsonProperty("versionId")
    private UUID versionId;

    @NotBlank(message = "ruleTypeCode không được để trống")
    @JsonProperty("ruleTypeCode")
    private String ruleTypeCode;

    @JsonProperty("policyKind")
    private PolicyKind policyKind;

    @JsonProperty("mergeStrategy")
    private PolicyMergeStrategy mergeStrategy;

    @NotNull(message = "ownerScope không được để trống")
    @JsonProperty("ownerScope")
    private PolicyOwnerScope ownerScope;

    @JsonProperty("ownerId")
    private UUID ownerId;

    @JsonProperty("effectiveFrom")
    private Instant effectiveFrom;

    @JsonProperty("effectiveTo")
    private Instant effectiveTo;

    @Valid
    @JsonProperty("parameters")
    private List<ParameterDraftInput> parameters;

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public UUID getVersionId() {
        return versionId;
    }

    public void setVersionId(UUID versionId) {
        this.versionId = versionId;
    }

    public String getRuleTypeCode() {
        return ruleTypeCode;
    }

    public void setRuleTypeCode(String ruleTypeCode) {
        this.ruleTypeCode = ruleTypeCode;
    }

    public PolicyKind getPolicyKind() {
        return policyKind;
    }

    public void setPolicyKind(PolicyKind policyKind) {
        this.policyKind = policyKind;
    }

    public PolicyMergeStrategy getMergeStrategy() {
        return mergeStrategy;
    }

    public void setMergeStrategy(PolicyMergeStrategy mergeStrategy) {
        this.mergeStrategy = mergeStrategy;
    }

    public PolicyOwnerScope getOwnerScope() {
        return ownerScope;
    }

    public void setOwnerScope(PolicyOwnerScope ownerScope) {
        this.ownerScope = ownerScope;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(UUID ownerId) {
        this.ownerId = ownerId;
    }

    public Instant getEffectiveFrom() {
        return effectiveFrom;
    }

    public void setEffectiveFrom(Instant effectiveFrom) {
        this.effectiveFrom = effectiveFrom;
    }

    public Instant getEffectiveTo() {
        return effectiveTo;
    }

    public void setEffectiveTo(Instant effectiveTo) {
        this.effectiveTo = effectiveTo;
    }

    public List<ParameterDraftInput> getParameters() {
        return parameters;
    }

    public void setParameters(List<ParameterDraftInput> parameters) {
        this.parameters = parameters;
    }
}
