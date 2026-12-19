package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.api.working.MemberWorkingQueryApi;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.api.working.WorkingHistoryView;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Kỳ làm việc và danh bạ nhân viên. Quyền đối chiếu mã thật đã seed tại
 * HEAD: xem danh bạ STAFF_READ/MEMBER_READ/MEMBERSHIP_DIRECTORY, quản lý
 * kỳ STAFF_MANAGE/MEMBER_MANAGE, đổi vai trò ROLE_ASSIGN. Các mã cũ
 * MEMBERSHIP_MANAGEMENT/MEMBERSHIP_TERMINATION/ROLE_ASSIGNMENT không có
 * seed nên không còn dùng làm cổng endpoint. Service kiểm tra lại
 * WorkingContext, nhánh tổ chức và rào Owner/cấp trên trong transaction.
 */
@RestController
@RequestMapping("/api/v1/memberships/working")
@RequiredArgsConstructor
public class MemberWorkingController {
    private final MemberWorkingQueryApi queries;
    private final MemberWorkingWriteApi writes;

    public record RoleChange(String roleId, String reason, Long expectedVersion) {
    }

    public record BulkRoleChange(List<String> workingIds, String roleId, String reason) {
    }

    public record DateChange(LocalDate start, LocalDate end, String timeZoneId, String reason,
            Long expectedVersion) {
    }

    public record ChangeReason(String reason, Long expectedVersion) {
    }

    /** Mutation danh bạ bắt buộc expectedVersion của kỳ đang hiển thị. */
    private Long requiredVersion(Long expectedVersion) {
        if (expectedVersion == null) {
            throw new BusinessException("Thiếu phiên bản kỳ làm việc, hãy tải lại danh bạ.",
                    HttpStatus.BAD_REQUEST, "WORKING_EXPECTED_VERSION_REQUIRED");
        }
        return expectedVersion;
    }

    @GetMapping("/me")
    public Optional<WorkingContextView> ownCurrent() {
        return queries.ownCurrentWorking();
    }

    @GetMapping("/me/history")
    public Page<WorkingHistoryView> ownHistory(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return queries.ownHistory(PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100))));
    }

    @GetMapping
    @RequirePermission(action = "STAFF_READ,MEMBER_READ,MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public Page<WorkingContextView> findByPlace(@RequestParam String scope, @RequestParam String spaceId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.findByPlace(scope, spaceId, PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100))));
    }

    /**
     * Danh bạ kỳ làm việc theo WorkingContext của tab: GROUP thấy cả cây
     * con, MERCHANT thấy Merchant + Store, STORE chỉ chính Store. Lọc cấp
     * và tổ chức con qua level/childSpaceId trong phạm vi context.
     */
    @GetMapping("/context-directory")
    @RequirePermission(action = "STAFF_READ,MEMBER_READ,MEMBERSHIP_DIRECTORY,STAFF_MANAGE,MEMBER_MANAGE",
            resourceType = "MEMBERSHIP")
    public Page<MemberWorkingQueryApi.WorkingDirectoryEntry> contextDirectory(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String childSpaceId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.contextDirectory(contextType, contextId, level, childSpaceId, keyword, status,
                PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    /** Chi tiết kỳ trong context: lịch sử kỳ và đơn gia hạn đang sống. */
    @GetMapping("/{workingId}/context-detail")
    @RequirePermission(action = "STAFF_READ,MEMBER_READ,MEMBERSHIP_DIRECTORY,STAFF_MANAGE,MEMBER_MANAGE",
            resourceType = "MEMBERSHIP")
    public MemberWorkingQueryApi.WorkingDetail contextDetail(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String workingId) {
        return queries.contextDetail(contextType, contextId, workingId);
    }

    /** Role ứng viên đổi vai trò theo Phương án A cho tổ chức đích của kỳ. */
    @GetMapping("/{workingId}/role-candidates")
    @RequirePermission(action = "ROLE_ASSIGN", resourceType = "MEMBERSHIP")
    public List<MemberWorkingQueryApi.RoleCandidateView> roleCandidates(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String workingId) {
        return queries.roleCandidates(contextType, contextId, workingId);
    }

    @PutMapping("/{workingId}/role")
    @RequirePermission(action = "ROLE_ASSIGN", resourceType = "MEMBERSHIP")
    public WorkingContextView role(@PathVariable String workingId, @RequestBody RoleChange request) {
        return writes.updateRole(workingId, request.roleId(), request.reason(),
                requiredVersion(request.expectedVersion()));
    }

    @PutMapping("/roles/bulk")
    @RequirePermission(action = "ROLE_ASSIGN", resourceType = "MEMBERSHIP")
    public List<WorkingContextView> bulkRole(@RequestBody BulkRoleChange request) {
        return writes.bulkUpdateRole(request.workingIds(), request.roleId(), request.reason());
    }

    @PutMapping("/{workingId}/term")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public WorkingContextView term(@PathVariable String workingId, @RequestBody DateChange request) {
        return writes.updateTimeWorking(workingId, request.start(), request.end(), request.timeZoneId(),
                request.reason(), requiredVersion(request.expectedVersion()));
    }

    @PostMapping("/{workingId}/activate")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public WorkingContextView activate(@PathVariable String workingId, @RequestBody ChangeReason request) {
        return writes.activateWorking(workingId, request.reason(), requiredVersion(request.expectedVersion()));
    }

    @PostMapping("/{workingId}/terminate")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public WorkingContextView terminate(@PathVariable String workingId, @RequestBody ChangeReason request) {
        return writes.terminateWorking(workingId, request.reason(), requiredVersion(request.expectedVersion()));
    }

    @PostMapping("/{workingId}/member/suspend")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public WorkingContextView suspendMember(@PathVariable String workingId, @RequestBody ChangeReason request) {
        return writes.suspendMember(workingId, request.reason(), requiredVersion(request.expectedVersion()));
    }

    @PostMapping("/{workingId}/member/activate")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public WorkingContextView activateMember(@PathVariable String workingId, @RequestBody ChangeReason request) {
        return writes.activateMember(workingId, request.reason(), requiredVersion(request.expectedVersion()));
    }

    public record BulkMemberStatus(List<String> workingIds, @jakarta.validation.constraints.NotNull Boolean suspended,
            String reason) {
    }

    @PostMapping("/members/status")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public List<WorkingContextView> bulkMemberStatus(@jakarta.validation.Valid @RequestBody BulkMemberStatus request) {
        return writes.bulkSetMemberSuspended(request.workingIds(), request.suspended(), request.reason());
    }

    @GetMapping("/directory")
    @RequirePermission(action = "STAFF_READ,MEMBER_READ,MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public Page<MemberWorkingQueryApi.DirectoryEntry> directory(@RequestParam String scope,
            @RequestParam String spaceId, @RequestParam(required = false) String memberId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.directory(scope, spaceId, memberId, keyword,
                PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    @GetMapping("/{workingId}")
    @RequirePermission(action = "STAFF_READ,MEMBER_READ,MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public MemberWorkingQueryApi.DirectoryEntry detail(@PathVariable String workingId) {
        return queries.memberDetail(workingId);
    }

    @GetMapping("/history")
    @RequirePermission(action = "STAFF_READ,MEMBER_READ,MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public Page<WorkingHistoryView> managedHistory(@RequestParam String scope, @RequestParam String spaceId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.managedHistory(scope, spaceId, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }
}
