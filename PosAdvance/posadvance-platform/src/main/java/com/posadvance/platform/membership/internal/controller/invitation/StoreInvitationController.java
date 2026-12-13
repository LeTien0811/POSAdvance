package com.posadvance.platform.membership.internal.controller.invitation;

import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStoreInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.InvitationTokenRequest;
import com.posadvance.platform.membership.internal.service.invitation.InvitationReadService;
import com.posadvance.platform.membership.internal.service.invitation.InvitationIssueService;
import com.posadvance.platform.membership.internal.service.invitation.InvitationLifecycleService;
import com.posadvance.platform.membership.internal.service.invitation.InvitationReadService.StoreInvitationResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

@RestController
@RequestMapping("/api/v1/store-invitations")
@RequiredArgsConstructor
public class StoreInvitationController {
    private final InvitationReadService invitations;
    private final InvitationIssueService issue;
    private final InvitationLifecycleService lifecycle;

    @GetMapping("/stores/{storeId}")
    @RequirePermission(action = "MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public Page<StoreInvitationResponse> list(@PathVariable String storeId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return lifecycle.listStore(storeId, PageRequest.of(Math.max(0, page), Math.max(1, Math.min(100, size))));
    }

    private final com.posadvance.platform.membership.internal.service.invitation.InvitationDraftService drafts;

    @PostMapping("/stores/{storeId}")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public StoreInvitationResponse create(@PathVariable String storeId,
            @Valid @RequestBody CreateStoreInvitationRequest request) {
        return issue.createStore(storeId, request);
    }

    @PostMapping("/{id}/inspect")
    @RateLimit(value = "inspect-store-invitation", limit = 10, period = 60)
    public StoreInvitationResponse inspect(@PathVariable String id, @Valid @RequestBody InvitationTokenRequest request) {
        return invitations.inspectStore(id, request.token());
    }

    @PostMapping("/{id}/accept")
    @RateLimit(value = "accept-store-invitation", limit = 10, period = 60)
    public StoreInvitationResponse accept(@PathVariable String id, @Valid @RequestBody InvitationTokenRequest request) {
        return lifecycle.acceptStore(id, request.token());
    }

    @PostMapping("/{id}/decline")
    @RateLimit(value = "decline-store-invitation", limit = 10, period = 60)
    public StoreInvitationResponse decline(@PathVariable String id, @Valid @RequestBody InvitationTokenRequest request) {
        return lifecycle.declineStore(id, request.token());
    }

    @PostMapping("/stores/{storeId}/{id}/revoke")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public StoreInvitationResponse revoke(@PathVariable String storeId, @PathVariable String id, @RequestParam Long version) {
        return lifecycle.manageStore(storeId, id, version, false);
    }

    @PostMapping("/stores/{storeId}/{id}/reissue")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public StoreInvitationResponse reissue(@PathVariable String storeId, @PathVariable String id, @RequestParam Long version) {
        return lifecycle.manageStore(storeId, id, version, true);
    }
    @GetMapping("/stores/{storeId}/drafts/{id}")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public com.posadvance.platform.membership.internal.dto.invitation.InvitationDraftResponse getDraft(@PathVariable String storeId, @PathVariable String id) {
        return drafts.detail(storeId, id);
    }

    @PostMapping("/stores/{storeId}/drafts")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public com.posadvance.platform.membership.internal.dto.invitation.InvitationDraftResponse createDraft(
            @PathVariable String storeId, @Valid @RequestBody CreateStoreInvitationRequest request) {
        return drafts.saveStore(storeId, null, null, request);
    }

    @org.springframework.web.bind.annotation.PutMapping("/stores/{storeId}/drafts/{id}")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public com.posadvance.platform.membership.internal.dto.invitation.InvitationDraftResponse editDraft(
            @PathVariable String storeId, @PathVariable String id, @RequestParam Long version,
            @Valid @RequestBody CreateStoreInvitationRequest request) {
        return drafts.saveStore(storeId, id, version, request);
    }

    @PostMapping("/stores/{storeId}/drafts/{id}/send")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public InvitationReadService.StoreInvitationResponse sendDraft(@PathVariable String storeId,
            @PathVariable String id, @RequestParam Long version) {
        return drafts.sendStore(storeId, id, version);
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/stores/{storeId}/drafts/{id}")
    @RequirePermission(action = "MEMBERSHIP_INVITATION", resourceType = "MEMBERSHIP", storeIdParam = "storeId")
    public void cancelDraft(@PathVariable String storeId, @PathVariable String id, @RequestParam Long version) {
        drafts.cancel(storeId, id, version);
    }
}
