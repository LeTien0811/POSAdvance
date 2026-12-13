package com.posadvance.platform.admin.api;

import java.util.Optional;
import java.util.UUID;

/**
 * Public module API for Authorization/Context resolver: source is ONLY
 * admin_schema.system_membership.
 */
public interface SystemMembershipQueryApi {
    Optional<AdminContracts.SystemMembershipView> activeByMembershipId(UUID id);

    Optional<AdminContracts.SystemMembershipView> activeByKeycloakUserId(String keycloakUserId);
}
