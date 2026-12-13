package com.posadvance.platform.authorization.api.dto.role;

/** Dữ liệu Role tại thời điểm đề xuất để Workflow phát hiện thay đổi trước khi duyệt. */
public record InvitationRoleSnapshot(String roleId, Long version, String permissionFingerprint) {
}
