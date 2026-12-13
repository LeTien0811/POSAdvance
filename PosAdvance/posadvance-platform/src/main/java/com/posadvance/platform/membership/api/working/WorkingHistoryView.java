package com.posadvance.platform.membership.api.working;

import java.time.Instant;

public record WorkingHistoryView(String historyId, String workingId, String workingScope, String workingSpaceId,
        String action, String beforeSnapshot, String afterSnapshot, String changedBy, Instant changedAt, String reason) {
}
