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
    private String roleId;
    private String code;
    private String name;
    private String description;
    private String roleScope;
    private RoleStatus status;
    
    private List<PermissionsResponse> permissions;
}
