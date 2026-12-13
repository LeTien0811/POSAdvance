package com.posadvance.platform.authorization.api.dto.role;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
public class UpdateBusinessRoleRequest {
    @jakarta.validation.constraints.NotNull
    private Long version;

    @NotBlank(message = "Tên vai trò không được để trống")
    @jakarta.validation.constraints.Size(max=255)
    private String name;

    @NotBlank(message = "Mô tả vai trò không được để trống")
    @jakarta.validation.constraints.Size(max=2000)
    private String description;

    @NotEmpty(message = "Danh sách các quyền hạn không được để trống")
    @jakarta.validation.Valid
    @jakarta.validation.constraints.Size(max=200)
    private List<@NotNull PermissionRequest> permissionCodes;
}
