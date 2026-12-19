package com.posadvance.platform.authorization.internal.controller;

import com.posadvance.platform.authorization.api.dto.audit.RoleAuditResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.dto.role.CreateBusinessRoleRequest;
import com.posadvance.platform.authorization.api.dto.role.UpdateBusinessRoleRequest;
import com.posadvance.platform.authorization.api.dto.role.HistoricalRoleSummary;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.api.role.BusinessRoleWriteApi;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/v1/business-roles")
@RequiredArgsConstructor
public class BusinessRoleController {
    private final BusinessRoleQueryApi roles;
    private final BusinessRoleWriteApi writes;
    private final CurrentActorContextProvider actors;

    @PostMapping
    @RequirePermission(action = "MEMBER_ROLE_MANAGE,ROLE_MANAGEMENT", resourceType = "ROLE")
    public BusinessRolesResponse create(@Valid @RequestBody CreateBusinessRoleRequest request) {
        return writes.createBusinessRole(request, actors.current().merchantId());
    }

    @PutMapping("/{roleId}")
    @RequirePermission(action = "MEMBER_ROLE_MANAGE,ROLE_MANAGEMENT", resourceType = "ROLE", resourceIdParam = "roleId")
    public BusinessRolesResponse update(@PathVariable String roleId, @Valid @RequestBody UpdateBusinessRoleRequest request) {
        return writes.updateBusinessRole(actors.current().merchantId(), roleId, request);
    }

    @PatchMapping("/{roleId}/status")
    @RequirePermission(action = "MEMBER_ROLE_MANAGE,ROLE_MANAGEMENT", resourceType = "ROLE", resourceIdParam = "roleId")
    public BusinessRolesResponse changeStatus(@PathVariable String roleId, @RequestParam Long version,
            @RequestParam RoleStatus status, @RequestParam(required = false) String replacementRoleId) {
        return writes.changeStatus(roleId, version, status, replacementRoleId);
    }

    @GetMapping
    @RequirePermission(action = "MEMBER_ROLE_READ,ROLE_DIRECTORY", resourceType = "ROLE")
    public Page<BusinessRolesResponse> search(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) String roleScope,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)));
        return roles.search(pageable, keyword, source, roleScope, status);
    }

    /** Catalogue role cấp hệ thống cho System Portal, lọc ADMIN/CUSTOMER. */
    @GetMapping("/system-catalogue")
    @RequirePermission(action = "SYSTEM_ROLE_MANAGEMENT", resourceType = "ROLE")
    public Page<BusinessRolesResponse> systemCatalogue(@RequestParam String level,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)));
        return roles.searchSystemCatalogue(pageable, level, keyword);
    }

    @GetMapping("/{roleId}")
    @RequirePermission(action = "MEMBER_ROLE_READ,ROLE_DIRECTORY", resourceType = "ROLE", resourceIdParam = "roleId")
    public BusinessRolesResponse detail(@PathVariable String roleId) {
        return roles.detail(roleId);
    }

    @GetMapping("/me/work-history/{domain}/{assignmentId}")
    public List<HistoricalRoleSummary> ownHistory(@PathVariable String domain, @PathVariable String assignmentId) {
        return roles.ownHistoricalRoles(domain, assignmentId);
    }

    @GetMapping("/{roleId}/history")
    @RequirePermission(action = "ROLE_AUDIT_READ", resourceType = "ROLE", resourceIdParam = "roleId")
    public Page<RoleAuditResponse> history(@PathVariable String roleId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)));
        return roles.history(roleId, pageable);
    }
}
