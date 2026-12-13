package com.posadvance.platform.authorization.api.dto.workSpace;

public record WorkspacePermission(
                String code,
                String resource,
                String action) {
}
