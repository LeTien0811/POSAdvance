package com.posadvance.platform.IdentityProvisioning.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RoleAssignmentData {
    @NotBlank(message = "keycloak user id is required")
    private String keycloakUserId;
    @NotBlank(message = "role is required")
    private String role;
}
