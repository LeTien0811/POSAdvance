package com.posadvance.platform.authorization.api.dto.catalogue;

import java.util.List;

/** DTO ghi catalogue hệ thống (System Portal), tách khỏi luồng role nghiệp vụ. */
public final class SystemCatalogueDtos {
    private SystemCatalogueDtos() {
    }

    /** Tạo role mẫu cấp hệ thống kèm tập permission ban đầu. */
    public record CreateRoleRequest(String code, String name, String description, String roleScope,
            List<String> permissionCodes) {
    }

    /** Sửa role: mã và scope bất biến, expectedVersion chống ghi đè đồng thời. */
    public record UpdateRoleRequest(String name, String description, Long expectedVersion,
            List<String> permissionCodes) {
    }

    /** Chuyển trạng thái ACTIVE/INACTIVE của role. */
    public record RoleStatusRequest(String status, Long expectedVersion) {
    }

    /** Tạo permission catalogue; serviceCode trống thì suy từ resource. */
    public record CreatePermissionRequest(String code, String resource, String action,
            String permissionScope, String description, String serviceCode) {
    }

    /** Sửa permission: mã và scope bất biến. */
    public record UpdatePermissionRequest(String resource, String action, String description) {
    }

    /** Chuyển trạng thái ACTIVE/INACTIVE của permission. */
    public record PermissionStatusRequest(String status) {
    }
}
