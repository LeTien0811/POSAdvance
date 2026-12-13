package com.posadvance.platform.membership.internal.dto.merchant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record TerminateMerchantStaffRequest(
                @NotNull @PositiveOrZero Long assignmentVersion,
                @NotBlank @Size(max = 1000) String reason) {
}
