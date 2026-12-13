package com.posadvance.platform.authorization.api.dto.authorization;

import com.posadvance.platform.authorization.internal.enums.AuthorizationDecision;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationResponse {
    private String decision;
    private String decisionId;
    private String reasonCode;
    private Long latencyMs;
    private String merchantId;
    private String membershipId;
    private String membershipType;

    public boolean isAllowed() {
        return AuthorizationDecision.ALLOW.getValue().equalsIgnoreCase(this.decision);
    }
}
