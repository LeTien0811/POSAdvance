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

    // Mã tường minh thay phần Lombok sinh tự động để biên dịch ổn định.
    public RoleAssignmentData() {}
    public RoleAssignmentData(String keycloakUserId, String role) {
        this.keycloakUserId = keycloakUserId;
        this.role = role;
    }
    public String getKeycloakUserId() { return keycloakUserId; }
    public void setKeycloakUserId(String keycloakUserId) { this.keycloakUserId = keycloakUserId; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

}
