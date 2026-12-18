package com.posadvance.platform.authorization.internal.controller;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.common.security.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/permissions")
@RequiredArgsConstructor
public class PermissionController {
    private final PermissionQueryApi permissions;

    @GetMapping
    @RequirePermission(action = "ROLE_MANAGEMENT,SYSTEM_ROLE_MANAGEMENT", resourceType = "PERMISSION")
    public Page<PermissionsResponse> search(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String roleScope,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return permissions.search(keyword, roleScope,
                PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100))));
    }
}
