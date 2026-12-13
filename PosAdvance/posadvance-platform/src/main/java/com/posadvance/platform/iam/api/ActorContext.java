package com.posadvance.platform.iam.api;

import java.util.Set;

/**
 * Public immutable representation of the authenticated caller context.
 */
public record ActorContext(
        String keycloakUserId,
        String merchantId,
        String storeId,
        String membershipType,
        Set<String> roles,
        Set<String> permissions
) {
}
