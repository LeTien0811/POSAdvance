package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.io.Serializable;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

/**
 * Yêu cầu so sánh kết quả thực thi giữa phiên bản hiện hành (PUBLISHED) và candidate version (PM-10 CompareEvaluations).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PolicyComparisonRequest implements Serializable {

    private com.posadvance.platform.policy.api.enums.PolicyEvaluationPurpose purpose;

    private static final long serialVersionUID = 1L;

    @NotNull(message = "policyId không được để trống")
    @JsonProperty("policyId")
    private UUID policyId;

    @NotNull(message = "candidateVersionId không được để trống")
    @JsonProperty("candidateVersionId")
    private UUID candidateVersionId;

    @JsonProperty("effectiveAt")
    private Instant effectiveAt;

    @JsonProperty("domainOperation")
    private String domainOperation;

    @JsonProperty("merchantId")
    private UUID merchantId;

    @JsonProperty("storeId")
    private UUID storeId;

    @JsonProperty("currency")
    private String currency;

    @JsonProperty("unit")
    private String unit;

    @JsonProperty("scale")
    private Integer scale;

    @JsonProperty("roundingMode")
    private RoundingMode roundingMode;

    @JsonProperty("sampleRuntimeFacts")
    private PolicyEvaluationFacts sampleRuntimeFacts;

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public UUID getCandidateVersionId() {
        return candidateVersionId;
    }

    public void setCandidateVersionId(UUID candidateVersionId) {
        this.candidateVersionId = candidateVersionId;
    }

    public Instant getEffectiveAt() {
        return effectiveAt;
    }

    public void setEffectiveAt(Instant effectiveAt) {
        this.effectiveAt = effectiveAt;
    }

    public String getDomainOperation() {
        return domainOperation;
    }

    public void setDomainOperation(String domainOperation) {
        this.domainOperation = domainOperation;
    }

    public UUID getMerchantId() {
        return merchantId;
    }

    public void setMerchantId(UUID merchantId) {
        this.merchantId = merchantId;
    }

    public UUID getStoreId() {
        return storeId;
    }

    public void setStoreId(UUID storeId) {
        this.storeId = storeId;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public Integer getScale() {
        return scale;
    }

    public void setScale(Integer scale) {
        this.scale = scale;
    }

    public RoundingMode getRoundingMode() {
        return roundingMode;
    }

    public void setRoundingMode(RoundingMode roundingMode) {
        this.roundingMode = roundingMode;
    }

    public PolicyEvaluationFacts getSampleRuntimeFacts() {
        return sampleRuntimeFacts;
    }

    public void setSampleRuntimeFacts(PolicyEvaluationFacts sampleRuntimeFacts) {
        this.sampleRuntimeFacts = sampleRuntimeFacts;
    }
}
