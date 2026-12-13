package com.posadvance.platform.group.internal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record GroupProfileRequest(@NotBlank @Size(max = 255) String name,
        @NotNull @PositiveOrZero Long version) {
}
