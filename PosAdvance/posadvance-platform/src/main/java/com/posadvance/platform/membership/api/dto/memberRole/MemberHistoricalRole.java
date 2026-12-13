package com.posadvance.platform.membership.api.dto.memberRole;

import java.time.LocalDateTime;

/** Liên kết Role đã lưu trên một phân công của chính Member. */
public record MemberHistoricalRole(String roleLinkId, String roleId, String status, Long revision,
        LocalDateTime assignedAt, LocalDateTime revokedAt) {
}
