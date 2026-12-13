package com.posadvance.platform.admin.api;

import java.util.UUID;

/**
 * Authorization module MUST additionally enforce its own scoped permission and
 * target checks.
 */
public interface SupportGrantQueryApi {
    boolean hasApprovedGrant(UUID supportRequestId, String keycloakUserId,
            String targetMerchantId, String action);
}
