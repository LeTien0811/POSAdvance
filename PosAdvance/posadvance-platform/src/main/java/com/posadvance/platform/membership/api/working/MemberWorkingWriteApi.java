package com.posadvance.platform.membership.api.working;

import java.time.LocalDate;
import java.util.List;

/** Các thao tác quản lý nhân viên; bootstrap Owner và tiếp nhận lời mời có contract riêng. */
public interface MemberWorkingWriteApi {
    WorkingContextView joinWorking(JoinWorkingRequest request);

    WorkingContextView activateWorking(String workingId, String reason);

    WorkingContextView terminateWorking(String workingId, String reason);

    WorkingContextView expireWorking(String workingId, String reason);

    WorkingContextView suspendMember(String workingId, String reason);

    WorkingContextView activateMember(String workingId, String reason);

    List<WorkingContextView> bulkSetMemberSuspended(List<String> workingIds, boolean suspended, String reason);

    /** Called during retirement while holding the transaction identity fence. */
    void replaceRetiredRoles(List<String> workingIds, String retiredRole, String replacementRole);

    WorkingContextView updateRole(String workingId, String roleId, String reason);

    List<WorkingContextView> bulkUpdateRole(List<String> workingIds, String roleId, String reason);

    WorkingContextView updateTimeWorking(String workingId, LocalDate start, LocalDate end, String zone, String reason);

    // --- Commit 2 danh bạ: mutation có expectedVersion của kỳ làm việc.
    // Controller bắt buộc expectedVersion khác null; bản không version ở
    // trên chỉ còn cho caller nội bộ (bulk, thay role cũ) vẫn khóa dòng và
    // ghi lịch sử cùng transaction.

    /** Đổi role: Membership ACTIVE, kỳ chưa INACTIVE, lý do bắt buộc. */
    WorkingContextView updateRole(String workingId, String roleId, String reason, Long expectedVersion);

    /**
     * Sửa kỳ trực tiếp: chỉ rút ngắn workingEnd, sửa timeZoneId theo tổ
     * chức đích và chỉnh ngày khi PENDING. Kéo dài workingEnd hoặc đặt null
     * bị chặn, bắt buộc đơn gia hạn có xác nhận của member.
     */
    WorkingContextView updateTimeWorking(String workingId, LocalDate start, LocalDate end, String zone,
            String reason, Long expectedVersion);

    WorkingContextView terminateWorking(String workingId, String reason, Long expectedVersion);

    WorkingContextView suspendMember(String workingId, String reason, Long expectedVersion);

    WorkingContextView activateMember(String workingId, String reason, Long expectedVersion);

    WorkingContextView activateWorking(String workingId, String reason, Long expectedVersion);
}
