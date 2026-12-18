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
    public record RoleStatusRequest(String status, Long expectedVersion, String replacementRoleId) {
    }

    /**
     * Tạo permission catalogue; serviceCode trống thì suy từ resource.
     * grantClassification bắt buộc do admin chọn, không tự gán mặc định:
     * scope SYSTEM phải SYSTEM_ONLY, scope còn lại không được SYSTEM_ONLY.
     */
    public record CreatePermissionRequest(String code, String resource, String action,
            String permissionScope, String description, String serviceCode,
            String grantClassification) {
    }

    /** Sửa permission: mã và scope bất biến, đổi được phân loại cấp quyền. */
    public record UpdatePermissionRequest(String resource, String action, String description,
            String grantClassification, Long expectedVersion) {
    }

    /** Chuyển trạng thái ACTIVE/INACTIVE của permission, kèm expectedVersion. */
    public record PermissionStatusRequest(String status, Long expectedVersion) {
    }
}
