package com.posadvance.platform.authorization.api.dto.permission;

import com.posadvance.platform.authorization.api.permission.PermissionScope;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class PermissionsResponse {
    private String permissionId;
    private String code;
    private String resource;
    private String action;
    private PermissionScope permissionScope;
    private String description;
    private String status;
}
