package com.posadvance.platform.membership.internal.controller.invitation;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.membership.internal.dto.invitation.CreateWorkingContextInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.WorkingContextInvitationResponse;
import com.posadvance.platform.membership.internal.service.invitation.WorkingContextInvitationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Đầu vào hợp nhất mời thành viên theo WorkingContext của tab. Quyền
 * MEMBERSHIP_INVITATION + ROLE_ASSIGN và ma trận nhánh được service kiểm
 * tra lại theo context đã xác thực; annotation quyền theo Store không áp
 * dụng vì đích có thể là Group/Merchant/Store.
 */
@RestController
@RequestMapping("/api/v1/membership-invitations")
@RequiredArgsConstructor
public class WorkingContextInvitationController {
    private final WorkingContextInvitationService invitations;

    @GetMapping("/role-candidates")
    public WorkingContextInvitationService.Candidates roleCandidates(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam String targetScope, @RequestParam String targetId) {
        return invitations.candidates(contextType, contextId, targetScope, targetId);
    }

    @PostMapping
    public WorkingContextInvitationResponse create(
            @RequestHeader(value = WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @Valid @RequestBody CreateWorkingContextInvitationRequest request) {
        return invitations.create(contextType, contextId, request);
    }
}
