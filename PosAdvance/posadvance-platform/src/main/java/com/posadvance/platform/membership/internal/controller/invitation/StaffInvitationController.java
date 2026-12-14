package com.posadvance.platform.membership.internal.controller.invitation;

import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.internal.dto.invitation.InvitationTokenRequest;
import com.posadvance.platform.membership.internal.dto.invitation.StaffInvitationResponse;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStaffInvitationRequest;
import com.posadvance.platform.membership.internal.service.invitation.InvitationReadService;
import com.posadvance.platform.membership.internal.service.invitation.InvitationDraftService;
import com.posadvance.platform.membership.internal.service.invitation.InvitationIssueService;
import com.posadvance.platform.membership.internal.service.invitation.InvitationLifecycleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/staff-invitations")
@RequiredArgsConstructor
public class StaffInvitationController {
    private final InvitationReadService invitations;
    private final InvitationIssueService issue;
    private final InvitationLifecycleService lifecycle;

    private final com.posadvance.platform.membership.internal.service.invitation.InvitationDraftService drafts;

    @PostMapping
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP")
    public StaffInvitationResponse create(@Valid @RequestBody CreateStaffInvitationRequest request) {
        return issue.createStaff(request);
    }

    @GetMapping("/role-candidates")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public InvitationDraftService.Candidates roleCandidates(@RequestParam String scope,
            @RequestParam(required = false) String storeId) {
        return drafts.candidates(scope, storeId);
    }

    @GetMapping
    @RequirePermission(action = "MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public Page<StaffInvitationResponse> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return invitations.listStaff(PageRequest.of(Math.max(0, page), Math.max(1, Math.min(100, size)),
                Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    @PostMapping("/{id}/inspect")
    @RateLimit(value = "inspect-staff-invitation", limit = 10, period = 60)
    public StaffInvitationResponse inspect(@PathVariable String id, @Valid @RequestBody InvitationTokenRequest request) {
        return invitations.inspectStaff(id, request.token());
    }

    @PostMapping("/{id}/accept")
    @RateLimit(value = "accept-staff-invitation", limit = 10, period = 60)
    public StaffInvitationResponse accept(@PathVariable String id, @Valid @RequestBody InvitationTokenRequest request) {
        return lifecycle.acceptStaff(id, request.token());
    }

    @PostMapping("/{id}/decline")
    @RateLimit(value = "decline-staff-invitation", limit = 10, period = 60)
    public StaffInvitationResponse decline(@PathVariable String id, @Valid @RequestBody InvitationTokenRequest request) {
        return lifecycle.declineStaff(id, request.token());
    }

    @PostMapping("/{id}/revoke")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP")
    public StaffInvitationResponse revoke(@PathVariable String id, @RequestParam Long version) {
        return lifecycle.manageStaff(id, version, false);
    }

    @PostMapping("/{id}/reissue")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP")
    public StaffInvitationResponse reissue(@PathVariable String id, @RequestParam Long version) {
        return lifecycle.manageStaff(id, version, true);
    }
    @GetMapping("/drafts/{id}")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP")
    public com.posadvance.platform.membership.internal.dto.invitation.InvitationDraftResponse getDraft(@PathVariable String id) {
        return drafts.detail(null, id);
    }

    @PostMapping("/drafts")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP")
    public com.posadvance.platform.membership.internal.dto.invitation.InvitationDraftResponse createDraft(
            @Valid @RequestBody CreateStaffInvitationRequest request) {
        return drafts.saveStaff(null, null, request);
    }

    @org.springframework.web.bind.annotation.PutMapping("/drafts/{id}")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP")
    public com.posadvance.platform.membership.internal.dto.invitation.InvitationDraftResponse editDraft(
            @PathVariable String id, @RequestParam Long version, @Valid @RequestBody CreateStaffInvitationRequest request) {
        return drafts.saveStaff(id, version, request);
    }

    @PostMapping("/drafts/{id}/send")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP")
    public StaffInvitationResponse sendDraft(@PathVariable String id, @RequestParam Long version) {
        return drafts.sendStaff(id, version);
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/drafts/{id}")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP")
    public void cancelDraft(@PathVariable String id, @RequestParam Long version) {
        drafts.cancel(null, id, version);
    }
}
