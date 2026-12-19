package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.internal.dto.renewal.RenewalDecisionRequest;
import com.posadvance.platform.membership.internal.dto.renewal.RenewalDraftRequest;
import com.posadvance.platform.membership.internal.dto.renewal.RenewalResponse;
import com.posadvance.platform.membership.internal.service.working.RenewalApprovalExecution;
import com.posadvance.platform.membership.internal.service.working.WorkingRenewalService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Gia hạn kỳ làm việc theo WorkingContext (commit 3/6). Quyền thật đã seed:
 * lập/sửa/gửi/hủy/duyệt STAFF_MANAGE hoặc MEMBER_MANAGE, xem quản lý thêm
 * STAFF_READ/MEMBER_READ/MEMBERSHIP_DIRECTORY. Endpoint tự phục vụ /me,
 * sign, reject không yêu cầu quyền danh bạ: chỉ chính member, đơn người
 * khác trả 404, có rate limit. Header X-Context-Type/X-Context-Id của tab
 * được service đối chiếu với nhánh của kỳ đích. Thứ tự: Staff lập -> member
 * ký -> quản lý duyệt -> scheduler áp dụng.
 */
@RestController
@RequestMapping("/api/v1/memberships/working/renewals")
@RequiredArgsConstructor
public class WorkingRenewalController {
    private final WorkingRenewalService renewals;
    private final RenewalApprovalExecution approval;

    @PostMapping
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public RenewalResponse create(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @Valid @RequestBody RenewalDraftRequest request) {
        return renewals.draft(null, request, contextType, contextId);
    }

    @PatchMapping("/{id}")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public RenewalResponse edit(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String id, @Valid @RequestBody RenewalDraftRequest request) {
        return renewals.draft(id, request, contextType, contextId);
    }

    @PostMapping("/{id}/submit")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public RenewalResponse submit(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.submitOrCancel(id, request, false, contextType, contextId);
    }

    @PostMapping("/{id}/return-to-draft")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public RenewalResponse returnToDraft(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.returnUnsignedToDraft(id, request, contextType, contextId);
    }

    /** Member tự ký xác nhận đúng revision; không cần quyền danh bạ. */
    @PostMapping("/{id}/sign")
    @RateLimit(value = "working-renewal-sign", limit = 30, period = 60)
    public RenewalResponse sign(@PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.respond(id, request, false);
    }

    /** Member tự từ chối đơn của mình kèm lý do; không cần quyền danh bạ. */
    @PostMapping("/{id}/reject")
    @RateLimit(value = "working-renewal-sign", limit = 30, period = 60)
    public RenewalResponse reject(@PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.respond(id, request, true);
    }

    /** Quản lý trong nhánh duyệt trực tiếp sau khi member đã ký. */
    @PostMapping("/{id}/approve")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public RenewalResponse approve(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.decideByManager(id, request, true, contextType, contextId);
    }

    /** Quản lý trong nhánh từ chối sau khi member đã ký, kèm lý do. */
    @PostMapping("/{id}/manager-reject")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public RenewalResponse managerReject(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.decideByManager(id, request, false, contextType, contextId);
    }

    @PostMapping("/{id}/approval-request")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public RenewalResponse submitForReview(@PathVariable String id, @RequestParam @NotBlank String contentHash) {
        return approval.submitForReview(id, contentHash);
    }

    @PostMapping("/{id}/cancel")
    @RequirePermission(action = "STAFF_MANAGE,MEMBER_MANAGE", resourceType = "MEMBERSHIP")
    public RenewalResponse cancel(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String id, @Valid @RequestBody RenewalDecisionRequest request) {
        return renewals.submitOrCancel(id, request, true, contextType, contextId);
    }

    @GetMapping("/me")
    @RateLimit(value = "working-renewal-own", limit = 60, period = 60)
    public Page<RenewalResponse> own(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return renewals.own(PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    /** Chi tiết revision đơn của chính member; đơn người khác 404. */
    @GetMapping("/me/{id}")
    @RateLimit(value = "working-renewal-own", limit = 60, period = 60)
    public RenewalResponse ownDetail(@PathVariable String id) {
        return renewals.ownDetail(id);
    }

    @GetMapping("/managed")
    @RequirePermission(action = "STAFF_READ,MEMBER_READ,MEMBERSHIP_DIRECTORY,STAFF_MANAGE,MEMBER_MANAGE",
            resourceType = "MEMBERSHIP")
    public Page<RenewalResponse> managed(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return renewals.managed(PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)),
                contextType, contextId, status);
    }

    @GetMapping("/{id}")
    @RequirePermission(action = "STAFF_READ,MEMBER_READ,MEMBERSHIP_DIRECTORY,STAFF_MANAGE,MEMBER_MANAGE",
            resourceType = "MEMBERSHIP")
    public RenewalResponse detail(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @PathVariable String id) {
        return renewals.detail(id, contextType, contextId);
    }
}
