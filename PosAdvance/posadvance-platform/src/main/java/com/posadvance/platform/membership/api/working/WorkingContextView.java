package com.posadvance.platform.membership.api.working;

import java.time.LocalDate;

public record WorkingContextView(
                String workingId,
                String memberId,
                String workingSpaceId,
                String scope,
                String memberType,
                String roleId,
                LocalDate workingStart,
                LocalDate workingEnd,
                String timeZoneId,
                String status,
                Long version) {
}
