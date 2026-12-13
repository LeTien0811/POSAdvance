package com.posadvance.platform.policy.api.dto;

import lombok.*;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateDraftFromVersionResponse {
    private UUID policyId;
    private UUID versionId;
    private int versionNo;
    private long revision;
    private String status;
    private UUID basedOnSourceVersionId;
    private int parameterSchemaVersion;
    private List<ParameterListResponse> parameters;
    private int sourceVersionNo;
}
