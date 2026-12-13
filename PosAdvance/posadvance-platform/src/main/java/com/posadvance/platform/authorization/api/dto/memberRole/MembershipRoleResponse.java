package com.posadvance.platform.authorization.api.dto.memberRole;

import java.time.LocalDateTime;

public record MembershipRoleResponse(
                String membershipId,
                String roleId,
                String status,
                String assignedBy,
                LocalDateTime assignedAt,
                String revokedBy,
                LocalDateTime revokedAt) {
}
