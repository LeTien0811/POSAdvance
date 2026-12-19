package com.posadvance.platform.membership.internal.dto.invitation;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Set;

/**
 * Lời mời Store native: contract chuẩn là đúng một {@code roleId} kèm
 * {@code phone} tùy chọn. {@code roleIds} chỉ còn để tương thích ngược với
 * caller cũ; Backend hợp nhất hai trường và vẫn ép đúng một role.
 */
public record CreateStoreInvitationRequest(
        @NotBlank @Size(max = 120) String firstName,
        @NotBlank @Size(max = 120) String lastName,
        @NotBlank @Email @Size(max = 320) String email,
        Set<@NotBlank String> roleIds,
        @NotNull LocalDate workingStart,
        LocalDate workingEnd,
        @NotBlank @Size(max = 64) String timeZoneId, String draftId, Long draftVersion,
        String roleId, @Size(max = 40) String phone) {
    public CreateStoreInvitationRequest(String firstName, String lastName, String email, Set<String> roleIds,
            LocalDate workingStart, LocalDate workingEnd, String timeZoneId) {
        this(firstName, lastName, email, roleIds, workingStart, workingEnd, timeZoneId, null, null, null, null);
    }

    public CreateStoreInvitationRequest(String firstName, String lastName, String email, Set<String> roleIds,
            LocalDate workingStart, LocalDate workingEnd, String timeZoneId, String draftId, Long draftVersion) {
        this(firstName, lastName, email, roleIds, workingStart, workingEnd, timeZoneId, draftId, draftVersion,
                null, null);
    }

    /** Hợp nhất roleId đơn lẻ với roleIds cũ; caller kiểm tra đúng một phần tử. */
    public Set<String> resolvedRoleIds() {
        java.util.Set<String> resolved = new java.util.TreeSet<>();
        if (roleIds != null) resolved.addAll(roleIds);
        if (roleId != null && !roleId.isBlank()) resolved.add(roleId.trim());
        return resolved;
    }
}
