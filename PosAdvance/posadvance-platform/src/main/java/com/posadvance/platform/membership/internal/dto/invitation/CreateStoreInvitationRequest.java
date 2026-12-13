package com.posadvance.platform.membership.internal.dto.invitation;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Set;

public record CreateStoreInvitationRequest(
        @NotBlank @Size(max = 120) String firstName,
        @NotBlank @Size(max = 120) String lastName,
        @NotBlank @Email @Size(max = 320) String email,
        @NotEmpty Set<@NotBlank String> roleIds,
        @NotNull LocalDate workingStart,
        LocalDate workingEnd,
        @NotBlank @Size(max = 64) String timeZoneId, String draftId, Long draftVersion) {
    public CreateStoreInvitationRequest(String firstName, String lastName, String email, Set<String> roleIds,
            LocalDate workingStart, LocalDate workingEnd, String timeZoneId) {
        this(firstName, lastName, email, roleIds, workingStart, workingEnd, timeZoneId, null, null);
    }
}
