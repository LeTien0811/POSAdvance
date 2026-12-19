package com.posadvance.platform.membership.internal.dto.invitation;

import jakarta.validation.constraints.*;
import java.util.Set;
import java.time.LocalDate;

public record CreateStaffInvitationRequest(
        @NotBlank @Size(max = 120) String firstName,
        @NotBlank @Size(max = 120) String lastName,
        @NotBlank @Email @Size(max = 320) String email,
        @Size(max = 40) String phone,
        @Size(max = 100) Set<@NotBlank String> roleIds,
        @NotBlank String membershipScope,
        @NotNull @Size(max = 100) Set<@NotBlank String> storeIds,
        @NotNull LocalDate workingStart,
        LocalDate workingEnd,
        @NotBlank @Size(max = 64) String timeZoneId, String draftId, Long draftVersion, String roleId) {
    public CreateStaffInvitationRequest(String firstName, String lastName, String email, String phone,
            Set<String> roleIds, String membershipScope, Set<String> storeIds,
            LocalDate workingStart, LocalDate workingEnd, String timeZoneId) {
        this(firstName, lastName, email, phone, roleIds, membershipScope, storeIds, workingStart, workingEnd,
                timeZoneId, null, null, null);
    }

    public CreateStaffInvitationRequest(String firstName, String lastName, String email, String phone,
            Set<String> roleIds, String membershipScope, Set<String> storeIds,
            LocalDate workingStart, LocalDate workingEnd, String timeZoneId, String draftId, Long draftVersion) {
        this(firstName, lastName, email, phone, roleIds, membershipScope, storeIds, workingStart, workingEnd,
                timeZoneId, draftId, draftVersion, null);
    }

    /** Contract chuẩn đúng một roleId; roleIds cũ chỉ để tương thích ngược. */
    public Set<String> resolvedRoleIds() {
        java.util.Set<String> resolved = new java.util.TreeSet<>();
        if (roleIds != null) resolved.addAll(roleIds);
        if (roleId != null && !roleId.isBlank()) resolved.add(roleId.trim());
        return resolved;
    }
}
