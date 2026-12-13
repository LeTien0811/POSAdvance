package com.posadvance.platform.authorization.api.role;

import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.dto.role.CreateBusinessRoleRequest;
import com.posadvance.platform.authorization.api.dto.role.UpdateBusinessRoleRequest;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;

public interface BusinessRoleWriteApi {
    BusinessRolesResponse createBusinessRole(CreateBusinessRoleRequest request, String merchantId);

    BusinessRolesResponse updateBusinessRole(String merchantId, String id, UpdateBusinessRoleRequest request);

    BusinessRolesResponse changeStatus(String id, Long expectedVersion, RoleStatus status, String replacementRoleId);

    /** Chỉ sử dụng trong transaction nâng cấp Owner lên Group. */
    void transferMerchantRolesToGroup(String merchantId, String groupId);

}
