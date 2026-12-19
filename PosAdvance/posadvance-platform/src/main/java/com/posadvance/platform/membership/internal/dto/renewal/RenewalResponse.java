package com.posadvance.platform.membership.internal.dto.renewal;

import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Đơn gia hạn trả cho FE. createdBy/createdByMe (commit 6/6) để FE biết
 * đơn do chính actor lập hay quản lý khác lập (sửa/gửi chỉ người lập,
 * không tự duyệt) mà không phải suy từ ID; createdByMe do Backend tính
 * theo actor đã xác thực của request, luồng nền/actor lạ trả false.
 * Tên hiển thị member/role/tổ chức chưa có trong response này: FE danh bạ
 * đã có tên từ context-directory, hộp thư member hiển thị phạm vi + kỳ;
 * bổ sung tên là việc riêng, không suy tên từ ID ở FE.
 */
public record RenewalResponse(String renewalId, String workingId, String memberId, String workingScope,
        String workingSpaceId, String roleId, LocalDate workingStart, LocalDate workingEnd, String timeZoneId,
        String description, WorkingRenewalStatus status, Long revision, String contentHash, Instant signedAt,
        Instant decidedAt, String decidedBy, String decisionReason, String newWorkingId, String previousRenewalId, Long version, String cancelledBy, String cancellationReason, Instant cancelledAt,
        String createdBy, boolean createdByMe) {
}
