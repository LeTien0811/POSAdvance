package com.posadvance.platform.authorization.api.dto.authorization;

public record LocalAuthorizationDecisionDto(
                boolean allowed,
                String decisionId,
                String reasonCode,
                String merchantId,
                String membershipId,
                String membershipType) {
}
