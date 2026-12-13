package com.posadvance.platform.membership.internal.dto.renewal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record RenewalDraftRequest(@NotBlank String workingId, @NotNull LocalDate workingStart,
        @NotNull LocalDate workingEnd, String roleId, @Size(max = 2000) String description, Long version) {
}
