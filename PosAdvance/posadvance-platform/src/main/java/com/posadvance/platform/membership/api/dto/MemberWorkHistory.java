package com.posadvance.platform.membership.api.dto;

import java.time.Instant;

/** Một phân công đã lưu, bao gồm cả phân công hiện tại và những lần làm việc trước. */
public record MemberWorkHistory(
        String assignmentId,
        String workplaceDomain,
        String merchantId,
        String storeId,
        String membershipType,
        String workingScope,
        String workingStatus,
        Instant startedAt,
        Instant endedAt) {
}
