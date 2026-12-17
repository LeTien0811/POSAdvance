package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.api.working.MemberWorkingQueryApi;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.api.working.WorkingHistoryView;
import java.time.LocalDate;
import java.util.Optional;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/memberships/working")
@RequiredArgsConstructor
public class MemberWorkingController {
    private final MemberWorkingQueryApi queries;
    private final MemberWorkingWriteApi writes;

    public record RoleChange(String roleId, String reason) {
    }

    public record BulkRoleChange(List<String> workingIds, String roleId, String reason) {
    }

    public record DateChange(LocalDate start, LocalDate end, String timeZoneId, String reason) {
    }

    public record ChangeReason(String reason) {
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
    @RequirePermission(action = "MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public Page<WorkingContextView> findByPlace(@RequestParam String scope, @RequestParam String spaceId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.findByPlace(scope, spaceId, PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100))));
    }

    @PutMapping("/{workingId}/role")
    @RequirePermission(action = "ROLE_ASSIGNMENT", resourceType = "MEMBERSHIP")
    public WorkingContextView role(@PathVariable String workingId, @RequestBody RoleChange request) {
        return writes.updateRole(workingId, request.roleId(), request.reason());
    }

    @PutMapping("/roles/bulk")
    @RequirePermission(action = "ROLE_ASSIGNMENT", resourceType = "MEMBERSHIP")
    public List<WorkingContextView> bulkRole(@RequestBody BulkRoleChange request) {
        return writes.bulkUpdateRole(request.workingIds(), request.roleId(), request.reason());
    }

    @PutMapping("/{workingId}/term")
    @RequirePermission(action = "MEMBERSHIP_MANAGEMENT", resourceType = "MEMBERSHIP")
    public WorkingContextView term(@PathVariable String workingId, @RequestBody DateChange request) {
        return writes.updateTimeWorking(workingId, request.start(), request.end(), request.timeZoneId(),
                request.reason());
    }

    @PostMapping("/{workingId}/activate")
    @RequirePermission(action = "MEMBERSHIP_MANAGEMENT", resourceType = "MEMBERSHIP")
    public WorkingContextView activate(@PathVariable String workingId, @RequestBody ChangeReason request) {
        return writes.activateWorking(workingId, request.reason());
    }

    @PostMapping("/{workingId}/terminate")
    @RequirePermission(action = "MEMBERSHIP_TERMINATION", resourceType = "MEMBERSHIP")
    public WorkingContextView terminate(@PathVariable String workingId, @RequestBody ChangeReason request) {
        return writes.terminateWorking(workingId, request.reason());
    }

    @PostMapping("/{workingId}/member/suspend")
    @RequirePermission(action = "MEMBERSHIP_MANAGEMENT", resourceType = "MEMBERSHIP")
    public WorkingContextView suspendMember(@PathVariable String workingId, @RequestBody ChangeReason request) {
        return writes.suspendMember(workingId, request.reason());
    }

    @PostMapping("/{workingId}/member/activate")
    @RequirePermission(action = "MEMBERSHIP_MANAGEMENT", resourceType = "MEMBERSHIP")
    public WorkingContextView activateMember(@PathVariable String workingId, @RequestBody ChangeReason request) {
        return writes.activateMember(workingId, request.reason());
    }

    public record BulkMemberStatus(List<String> workingIds, @jakarta.validation.constraints.NotNull Boolean suspended,
            String reason) {
    }

    @PostMapping("/members/status")
    @RequirePermission(action = "MEMBERSHIP_MANAGEMENT", resourceType = "MEMBERSHIP")
    public List<WorkingContextView> bulkMemberStatus(@jakarta.validation.Valid @RequestBody BulkMemberStatus request) {
        return writes.bulkSetMemberSuspended(request.workingIds(), request.suspended(), request.reason());
    }

    @GetMapping("/directory")
    @RequirePermission(action = "MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public Page<MemberWorkingQueryApi.DirectoryEntry> directory(@RequestParam String scope,
            @RequestParam String spaceId, @RequestParam(required = false) String memberId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.directory(scope, spaceId, memberId, keyword,
                PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    @GetMapping("/{workingId}")
    @RequirePermission(action = "MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public MemberWorkingQueryApi.DirectoryEntry detail(@PathVariable String workingId) {
        return queries.memberDetail(workingId);
    }

    @GetMapping("/history")
    @RequirePermission(action = "MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public Page<WorkingHistoryView> managedHistory(@RequestParam String scope, @RequestParam String spaceId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.managedHistory(scope, spaceId, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }
}
