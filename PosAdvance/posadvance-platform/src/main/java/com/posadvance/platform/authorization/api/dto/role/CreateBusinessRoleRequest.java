package com.posadvance.platform.authorization.api.dto.role;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

import com.posadvance.platform.authorization.api.dto.permission.PermissionRequest;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class CreateBusinessRoleRequest {
    @NotBlank(message = "Mã vai trò không được để trống")
    @jakarta.validation.constraints.Size(max = 255)
    private String code;

    @NotBlank(message = "Tên vai trò không được để trống")
    @jakarta.validation.constraints.Size(max = 255)
    private String name;

    @NotBlank(message = "Mô tả vai trò không được để trống")
    @jakarta.validation.constraints.Size(max = 2000)
    private String description;

    @NotEmpty(message = "Danh sách các quyền hạn không được để trống")
    @jakarta.validation.Valid
    @jakarta.validation.constraints.Size(max = 200)
    private List<@jakarta.validation.constraints.NotNull PermissionRequest> permissionCodes;
    /** Optional owner selector; the backend derives actual tenant/Store from the authenticated context. */
    @jakarta.validation.constraints.Pattern(regexp="MERCHANT|STORE")
    private String ownerDomain;
    @jakarta.validation.constraints.Pattern(regexp="MERCHANT|STORE")
    private String roleScope;
    public CreateBusinessRoleRequest(String code,String name,String description,List<PermissionRequest> permissions){this.code=code;this.name=name;this.description=description;this.permissionCodes=permissions;}

}
