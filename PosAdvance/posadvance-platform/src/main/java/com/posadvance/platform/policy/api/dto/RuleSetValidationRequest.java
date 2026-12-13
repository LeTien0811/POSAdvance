package com.posadvance.platform.policy.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Yêu cầu kiểm tra tiền hợp lệ và xung đột của một tập các Candidate Rules (PM-10 ValidateRuleSet).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RuleSetValidationRequest implements Serializable {

    /** Null means no aggregate composition has been declared. */
    private com.posadvance.platform.policy.api.enums.PolicyEvaluationComposition composition;

    private String currency;
    private String unit;

    private static final long serialVersionUID = 1L;

    @NotEmpty(message = "candidateRules không được để trống")
    @Valid
    @JsonProperty("candidateRules")
    private List<CandidateRuleInput> candidateRules;

    @JsonProperty("effectiveAt")
    private Instant effectiveAt;

    @JsonProperty("merchantId")
    private UUID merchantId;

    @JsonProperty("storeId")
    private UUID storeId;

    public List<CandidateRuleInput> getCandidateRules() {
        return candidateRules;
    }

    public void setCandidateRules(List<CandidateRuleInput> candidateRules) {
        this.candidateRules = candidateRules;
    }

    public Instant getEffectiveAt() {
        return effectiveAt;
    }

    public void setEffectiveAt(Instant effectiveAt) {
        this.effectiveAt = effectiveAt;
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
}
