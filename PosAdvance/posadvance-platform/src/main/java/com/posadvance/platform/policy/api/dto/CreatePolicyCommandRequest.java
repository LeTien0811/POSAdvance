package com.posadvance.platform.policy.api.dto;

import java.time.Instant;
import java.util.List;

import com.posadvance.platform.policy.internal.registry.PolicyParameterInput;

import jakarta.persistence.Column;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreatePolicyCommandRequest {
    @NotBlank(message = "Mã policy không được để trống")
    private String policyCode;

    @NotBlank(message = "Loại policy không được để trống")
    private String policyKind;

    @NotBlank(message = "Mô tả không được để trống")
    private String description;

    private Boolean mandatory;

    private String formulaCode;

    private Integer formulaVersion;

    private String sourcePolicyId;

    private String mergeStrategy;

    private List<PolicyParameterInput> parameters;

    private String ruleTypeCode;

    private String sourceReference;

    @Column(name = "effective_from")
    private Instant effectiveFrom;

    @Column(name = "effective_to")
    private Instant effectiveTo;
}
