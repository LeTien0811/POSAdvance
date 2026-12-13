package com.posadvance.platform.membership.internal.dto.renewal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record RenewalDecisionRequest(@NotNull @PositiveOrZero Long version, String contentHash,
        Boolean confirmed, @Size(max = 1000) String reason) {
}
