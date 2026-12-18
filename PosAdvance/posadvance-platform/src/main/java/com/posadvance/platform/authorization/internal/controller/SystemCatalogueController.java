package com.posadvance.platform.authorization.internal.controller;

import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.CreatePermissionRequest;
import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.CreateRoleRequest;
import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.PermissionStatusRequest;
import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.RoleStatusRequest;
import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.UpdatePermissionRequest;
import com.posadvance.platform.authorization.api.dto.catalogue.SystemCatalogueDtos.UpdateRoleRequest;
import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.internal.service.SystemCatalogueWriteService;
import com.posadvance.platform.common.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Ghi catalogue Role/Permission cấp hệ thống cho System Portal.
 * Phân loại công việc bằng permission SYSTEM_ROLE_MANAGEMENT;
 * service chốt thêm actor miền SYSTEM.
 */
@RestController
@RequestMapping("/api/v1/system/catalogue")
@RequiredArgsConstructor
public class SystemCatalogueController {
    private final SystemCatalogueWriteService writes;

    @PostMapping("/roles")
    @RequirePermission(action = "SYSTEM_ROLE_MANAGEMENT", resourceType = "ROLE")
    public BusinessRolesResponse createRole(@RequestBody CreateRoleRequest request) {
        return writes.createRole(request);
    }

    @PutMapping("/roles/{roleId}")
    @RequirePermission(action = "SYSTEM_ROLE_MANAGEMENT", resourceType = "ROLE", resourceIdParam = "roleId")
    public BusinessRolesResponse updateRole(@PathVariable String roleId,
            @RequestBody UpdateRoleRequest request) {
        return writes.updateRole(roleId, request);
    }

    @PatchMapping("/roles/{roleId}/status")
    @RequirePermission(action = "SYSTEM_ROLE_MANAGEMENT", resourceType = "ROLE", resourceIdParam = "roleId")
    public BusinessRolesResponse changeRoleStatus(@PathVariable String roleId,
            @RequestBody RoleStatusRequest request) {
        return writes.changeRoleStatus(roleId, request.status(), request.expectedVersion(), request.replacementRoleId());
    }

    @PostMapping("/permissions")
    @RequirePermission(action = "SYSTEM_ROLE_MANAGEMENT", resourceType = "PERMISSION")
    public PermissionsResponse createPermission(@RequestBody CreatePermissionRequest request) {
        return writes.createPermission(request);
    }

    @PutMapping("/permissions/{permissionId}")
    @RequirePermission(action = "SYSTEM_ROLE_MANAGEMENT", resourceType = "PERMISSION",
            resourceIdParam = "permissionId")
    public PermissionsResponse updatePermission(@PathVariable String permissionId,
            @RequestBody UpdatePermissionRequest request) {
        return writes.updatePermission(permissionId, request);
    }

    @PatchMapping("/permissions/{permissionId}/status")
    @RequirePermission(action = "SYSTEM_ROLE_MANAGEMENT", resourceType = "PERMISSION",
            resourceIdParam = "permissionId")
    public PermissionsResponse changePermissionStatus(@PathVariable String permissionId,
            @RequestBody PermissionStatusRequest request) {
        return writes.changePermissionStatus(permissionId, request.status(), request.expectedVersion());
    }
}
