package com.posadvance.platform.authorization.api.dto.decision;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DecisionLogEvent {
    private String decisionId;
    private String requestId;
    private String traceId;
    private String callerService;
    private String keycloakUserId;
    private String membershipId;
    private String merchantId;
    private String actionCode;
    private String resourceType;
    private String resourceId;
    private String storeId;
    private String contextData;
    private String decision;
    private String reasonCode;
    private Integer authorizationVersion;
    private Long latencyMs;
    private LocalDateTime createdAt;
}
