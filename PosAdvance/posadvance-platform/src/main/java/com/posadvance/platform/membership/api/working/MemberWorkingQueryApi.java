package com.posadvance.platform.membership.api.working;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface MemberWorkingQueryApi {
    Optional<WorkingContextView> ownCurrentWorking();

    Page<WorkingHistoryView> ownHistory(Pageable page);

    record DirectoryEntry(WorkingContextView work, String memberStatus, String statusReason, String displayName) {
    }

    DirectoryEntry memberDetail(String workingId);

    Page<DirectoryEntry> directory(String scope, String spaceId, String memberId, String keyword, Pageable page);

    Page<WorkingHistoryView> managedHistory(String scope, String spaceId, Pageable page);

    Page<WorkingContextView> findByPlace(String scope, String spaceId, Pageable page);

    /**
     * Một dòng danh bạ kỳ làm việc theo WorkingContext (commit 2). Backend
     * tính sẵn trạng thái hiệu lực thời gian thực, nhãn tiếng Việt, badge
     * Membership tách khỏi badge kỳ và cờ thao tác; FE không tự suy quyền.
     * workingEnd null nghĩa không thời hạn, workingEndLabel là
     * "Không thời hạn". effectiveStatus chỉ PENDING/WORKING/INACTIVE theo
     * quy ước [workingStart, workingEnd) tại timeZoneId của tổ chức đích;
     * overdueWarning bật khi kỳ đã quá workingEnd nhưng scheduler chưa
     * chuyển INACTIVE.
     */
    record WorkingDirectoryEntry(
            String workingId,
            String memberId,
            String displayName,
            String email,
            String phone,
            String workingScope,
            String workingSpaceId,
            String organizationName,
            String memberType,
            String roleId,
            String roleName,
            String roleCode,
            String roleScope,
            LocalDate workingStart,
            LocalDate workingEnd,
            String workingEndLabel,
            String timeZoneId,
            String workingStatus,
            String effectiveStatus,
            String effectiveStatusLabel,
            boolean overdueWarning,
            String memberStatus,
            String memberStatusReason,
            String memberStatusOrigin,
            Instant suspendedUntil,
            String membershipBadgeLabel,
            Long version,
            boolean editable,
            boolean canRenew,
            boolean canSuspend,
            boolean canActivateMember,
            boolean canTerminate,
            boolean canChangeRole,
            String disabledReason) {
    }

    /** Đơn gia hạn đang sống gắn với kỳ, hiển thị trong chi tiết. */
    record LiveRenewalView(
            String renewalId,
            String status,
            String roleId,
            LocalDate workingStart,
            LocalDate workingEnd,
            String timeZoneId,
            String createdBy,
            Long version) {
    }

    /** Chi tiết kỳ: dòng danh bạ, lịch sử kỳ và đơn gia hạn đang sống. */
    record WorkingDetail(
            WorkingDirectoryEntry entry,
            List<WorkingHistoryView> history,
            LiveRenewalView liveRenewal) {
    }

    /** Role ứng viên đổi vai trò, kèm cờ gán được và lý do không gán được. */
    record RoleCandidateView(
            String roleId,
            String name,
            String roleScope,
            long version,
            boolean assignable,
            String disabledReason) {
    }

    /**
     * Danh bạ theo WorkingContext đã xác thực từ header: GROUP thấy Group
     * và Merchant/Store trong Group, MERCHANT thấy Merchant và Store thuộc
     * Merchant, STORE chỉ chính Store. level/childSpaceId chỉ lọc thêm
     * trong cây con của context, lọc trước phân trang.
     */
    Page<WorkingDirectoryEntry> contextDirectory(String contextType, String contextId, String level,
            String childSpaceId, String keyword, String status, Pageable page);

    /** Chi tiết một kỳ trong WorkingContext; ngoài phạm vi trả 404. */
    WorkingDetail contextDetail(String contextType, String contextId, String workingId);

    /**
     * Role ứng viên đổi vai trò cho member của kỳ, theo Phương án A của
     * facade mời; chỉ khi actor có ROLE_ASSIGN và member trong context.
     */
    List<RoleCandidateView> roleCandidates(String contextType, String contextId, String workingId);
}
