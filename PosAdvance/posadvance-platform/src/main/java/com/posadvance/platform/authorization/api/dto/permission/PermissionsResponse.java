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
    // Backend tính theo grant_classification: chưa phân loại (null) thì
    // delegable/redelegable/grantable đều false. Frontend không tự suy diễn.
    private Boolean delegable;
    private Boolean systemOnly;
    // Tách grant khỏi redelegate (DEC-AUTH-02/07): protected grantable cho
    // Owner nhưng redelegable=false; frontend hiển thị cờ protected.
    private Boolean grantable;
    private Boolean redelegable;
    // Capability (DEC-AUTH) permission này thuộc về; null = không gắn capability.
    // FE/role preset dùng để ẩn/gắn nhãn khi capability chưa Effective;
    // backend vẫn enforce capability tại endpoint nghiệp vụ, không thay thế.
    private String requiredCapability;
    // Phân loại cấp quyền gốc để form quản trị chọn sẵn đúng giá trị hiện tại.
    private String grantClassification;
    // Phiên bản lạc quan chống hai admin sửa/đổi trạng thái ghi đè nhau.
    private Long version;
    // Lý do grantable=false (mã ổn định: PERMISSION_INACTIVE,
    // PERMISSION_PROTECTED_OWNER_ONLY, PERMISSION_NOT_CLASSIFIED,
    // PERMISSION_SYSTEM_ONLY, PERMISSION_SERVICE_ONLY,
    // CAPABILITY_NOT_SELECTED:<capability>); null khi grantable.
    private String disabledReason;
}
