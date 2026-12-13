package com.posadvance.platform.policy.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreatedPolicyResponse {
    private UUID policyId;
    private UUID versionId;
    private int versionNo;
    private String status;
    private String ownerScope;
    private UUID ownerId;
    private String ruleTypeCode;
    private List<ParameterListResponse> parameters;
    private Instant createdAt;
}
