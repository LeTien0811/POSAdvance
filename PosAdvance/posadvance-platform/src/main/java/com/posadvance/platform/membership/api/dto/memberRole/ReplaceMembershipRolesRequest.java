package com.posadvance.platform.membership.api.dto.memberRole;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Set;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ReplaceMembershipRolesRequest {
    @NotEmpty(message = "Vai trò không được để trống")
    @Size(max = 1, message = "Mỗi phân công chỉ được có một vai trò")
    private Set<@jakarta.validation.constraints.NotBlank String> roleIds;

    @Size(max = 255)
    private String storeId;

}
