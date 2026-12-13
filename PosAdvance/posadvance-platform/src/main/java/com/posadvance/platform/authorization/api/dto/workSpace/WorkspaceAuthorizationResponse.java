package com.posadvance.platform.authorization.api.dto.workSpace;

import java.util.Set;

import com.posadvance.platform.membership.api.dto.MemberWorkingSpaceDto;

public record WorkspaceAuthorizationResponse(
        MemberWorkingSpaceDto memberWorkingSpace,
        Set<String> availablePermissions,
        Set<WorkspaceStore> stores,
        Set<String> roles,
        Set<WorkspacePermission> permissions) {
}
