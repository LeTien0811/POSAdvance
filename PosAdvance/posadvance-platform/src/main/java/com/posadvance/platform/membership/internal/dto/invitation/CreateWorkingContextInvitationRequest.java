package com.posadvance.platform.membership.internal.dto.invitation;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Set;

/**
 * Lời mời theo WorkingContext: client chỉ chọn đích (targetScope +
 * targetId) trong phạm vi context đang chọn, Backend kiểm tra lại nhánh.
 * Contract chuẩn đúng một {@code roleId}; {@code roleIds} chỉ tương thích
 * ngược. {@code phone} tùy chọn.
 */
public record CreateWorkingContextInvitationRequest(
        @NotBlank String targetScope,
        @NotBlank String targetId,
        @NotBlank @Size(max = 120) String firstName,
        @NotBlank @Size(max = 120) String lastName,
        @NotBlank @Email @Size(max = 320) String email,
        @Size(max = 40) String phone,
        String roleId,
        Set<@NotBlank String> roleIds,
        @NotNull LocalDate workingStart,
        LocalDate workingEnd,
        @NotBlank @Size(max = 64) String timeZoneId) {

    /** Hợp nhất roleId đơn lẻ với roleIds cũ; Backend ép đúng một role. */
    public Set<String> resolvedRoleIds() {
        java.util.Set<String> resolved = new java.util.TreeSet<>();
        if (roleIds != null) resolved.addAll(roleIds);
        if (roleId != null && !roleId.isBlank()) resolved.add(roleId.trim());
        return resolved;
    }
}
