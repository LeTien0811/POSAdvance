package com.posadvance.platform.authorization.api.dto.role;

import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BusinessRolesResponse {
    private String merchantId;
    private String ownerStoreId;
    private String createdBy;
    private java.time.LocalDateTime createdAt;
    private Long version;
    private long assignedStaffCount;
    private boolean assignmentCountAvailable;
    private boolean editable;
    private boolean statusEditable;
    private boolean assignable;
    // Commit 2 (đọc theo WorkingContext): Backend tính, FE không tự suy.
    // sourceKind: SYSTEM_TEMPLATE (initialRole + owner SYSTEM/null đúng
    // predicate) hoặc ORGANIZATION (role pool của tổ chức).
    private String sourceKind;
    private String ownerScope;
    private String ownerId;
    private String ownerName;
    private String createdScope;
    private String createdSpaceId;
    private String createdSpaceName;
    private String sourceRoleId;
    // Số người đang giữ role, chỉ đếm trong nhánh WorkingContext của actor.
    private long holderCount;
    private boolean copyable;
    // Lý do không sửa/đổi trạng thái được (mã ổn định cho FE dịch);
    // null khi editable. Role mẫu vẫn copyable dù có disabledReason.
    private String disabledReason;
    // Commit 3 (PUT): phân biệt sửa metadata tại chỗ với tạo bản sao
    // CUSTOM_<UUID> khi đổi tập permission; bản sao không tự chuyển member.
    private boolean updatedInPlace;
    private boolean copiedToNewRole;
    private String roleId;
    private String code;
    private String name;
    private String description;
    private String roleScope;
    private RoleStatus status;
    
    private List<PermissionsResponse> permissions;
}
