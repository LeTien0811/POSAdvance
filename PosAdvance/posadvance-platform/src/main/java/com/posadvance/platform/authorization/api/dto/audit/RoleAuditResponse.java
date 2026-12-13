package com.posadvance.platform.authorization.api.dto.audit;

import java.time.Instant;

public record RoleAuditResponse(
    String auditId, 
    String merchantId, 
    String actorMembershipId, 
    String actorIdentityId,
        String actorKind,
        String targetMembershipId, 
        String roleId, 
        String permissionId, 
        String action,
        String beforeState, 
        String afterState, 
        String reason, 
        String correlationId, 
        Instant createdAt) {
}
