package com.posadvance.platform.membership.api.dto;

import java.time.Instant;
import java.time.LocalDate;

/** timeThresholdReached chỉ phản ánh thời gian, không thay thế kiểm tra quyền gia hạn. */
public record WorkTermResponse(String termId, long revision, LocalDate startDate, LocalDate endDate,
        String timeZoneId, Instant startsAt, Instant expiresAt, boolean timeThresholdReached, Instant createdAt) {
}
