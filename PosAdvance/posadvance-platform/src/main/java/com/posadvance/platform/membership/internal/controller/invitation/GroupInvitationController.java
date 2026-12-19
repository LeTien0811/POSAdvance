package com.posadvance.platform.membership.internal.controller.invitation;

import com.posadvance.platform.membership.internal.service.invitation.GroupInvitationService;
import com.posadvance.platform.membership.internal.service.invitation.GroupInvitationService.Draft;
import com.posadvance.platform.membership.internal.service.invitation.GroupInvitationService.View;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/group-invitations")
@RequiredArgsConstructor
public class GroupInvitationController {
    public record Token(@NotBlank @jakarta.validation.constraints.Size(max = 128) String token) {
        @Override public String toString() { return "InvitationToken[redacted]"; }
    }

    private final GroupInvitationService invitations;

    @PostMapping("/groups/{groupId}/drafts")
    public View create(@PathVariable String groupId, @Valid @RequestBody Draft draft) {
        return invitations.draft(groupId, null, null, draft);
    }

    @PutMapping("/groups/{groupId}/drafts/{id}")
    public View edit(@PathVariable String groupId, @PathVariable String id, @RequestParam long version,
            @Valid @RequestBody Draft draft) {
        return invitations.draft(groupId, id, version, draft);
    }

    @PostMapping("/{id}/send")
    public View send(@PathVariable String id, @RequestParam long version) {
        return invitations.send(id, version);
    }

    @GetMapping("/{id}")
    public View detail(@PathVariable String id) {
        return invitations.detail(id);
    }

    @GetMapping("/groups/{groupId}")
    public List<View> search(@PathVariable String groupId, @RequestParam(required = false) String email,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return invitations.search(groupId, email, page, size);
    }

    @com.posadvance.platform.common.ratelimit.RateLimit(value = "group-invitation-inspect", limit = 10, period = 60)
    @PostMapping("/{id}/inspect")
    public View inspect(@PathVariable String id, @Valid @RequestBody Token request) {
        return invitations.inspect(id, request.token());
    }

    @com.posadvance.platform.common.ratelimit.RateLimit(value = "group-invitation-accept", limit = 10, period = 60)
    @PostMapping("/{id}/accept")
    public View accept(@PathVariable String id, @Valid @RequestBody Token request) {
        return invitations.accept(id, request.token());
    }

    @com.posadvance.platform.common.ratelimit.RateLimit(value = "group-invitation-decline", limit = 10, period = 60)
    @PostMapping("/{id}/decline")
    public View decline(@PathVariable String id, @Valid @RequestBody Token request) {
        return invitations.decline(id, request.token());
    }

    @PostMapping("/{id}/revoke")
    public View revoke(@PathVariable String id, @RequestParam long version) {
        return invitations.revoke(id, version);
    }
}
