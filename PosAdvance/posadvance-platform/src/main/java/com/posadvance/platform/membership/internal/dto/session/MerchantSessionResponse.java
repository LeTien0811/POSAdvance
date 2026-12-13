package com.posadvance.platform.membership.internal.dto.session;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

import com.posadvance.platform.membership.internal.dto.workspace.MerchantWorkspaceResponse;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MerchantSessionResponse {
    private String message;
    private boolean hasMerchant;
    private boolean assignmentAuthority;
    private UserInfoDto merchantData;
    private String activeMerchantId;
    private List<MerchantWorkspaceResponse> workspaces;
    private String invitationLink;
    private String sessionStatus;
    private String groupId;
    private String groupName;
    private String workspaceScope;
    private List<PendingInvitation> invitations;

    public static record PendingInvitation(
            String invitationId,
            String targetDomain,
            String targetId,
            Instant expiresAt) {
    }

    public static record UserInfoDto(
            String username,
            String email) {
    }
}
