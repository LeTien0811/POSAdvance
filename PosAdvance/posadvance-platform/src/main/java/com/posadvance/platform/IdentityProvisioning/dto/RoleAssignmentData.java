package com.posadvance.platform.IdentityProvisioning.dto;

import java.util.Objects;

import jakarta.validation.constraints.NotBlank;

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


    // equals/hashCode/toString tường minh thay phần @Data của Lombok sinh tự động.
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RoleAssignmentData other = (RoleAssignmentData) o;
        return Objects.equals(keycloakUserId, other.keycloakUserId) && Objects.equals(role, other.role);
    }

    @Override
    public int hashCode() {
        return Objects.hash(keycloakUserId, role);
    }

    @Override
    public String toString() {
        return "RoleAssignmentData(" + "keycloakUserId=" + keycloakUserId + ", role=" + role + ")";
    }
}
