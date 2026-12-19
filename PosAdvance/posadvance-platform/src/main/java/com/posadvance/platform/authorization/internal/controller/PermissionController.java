package com.posadvance.platform.authorization.internal.controller;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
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
    private final CurrentActorContextProvider actors;

    @GetMapping
    @RequirePermission(action = "MEMBER_ROLE_MANAGE,ROLE_MANAGEMENT,SYSTEM_ROLE_MANAGEMENT", resourceType = "PERMISSION")
    public Page<PermissionsResponse> search(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String roleScope,
            @RequestParam(required = false) String level,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)));
        // System Portal lọc theo cấp ADMIN/CUSTOMER; actor SYSTEM bỏ trống
        // level mặc định catalogue ADMIN, không rơi vào luồng nghiệp vụ.
        if (level != null && !level.isBlank()) {
            return permissions.searchByLevel(keyword, level, pageable);
        }
        if ("SYSTEM".equals(actors.current().membershipScope())) {
            return permissions.searchByLevel(keyword, "ADMIN", pageable);
        }
        return permissions.search(keyword, roleScope, pageable);
    }
}
