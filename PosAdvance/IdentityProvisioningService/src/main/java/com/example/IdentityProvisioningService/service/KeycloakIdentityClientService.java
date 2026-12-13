package com.example.IdentityProvisioningService.service;

import java.util.Collections;
import java.util.List;

import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.UserResource;
import org.keycloak.representations.idm.RoleRepresentation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
public class KeycloakIdentityClientService {
    private final Keycloak keyCloak;
    @Value("${keycloak.realm}")
    private String realm;

    public void assignRole(String userId, String role) {
        if ("STORE_STAFF".equals(role)) {
            throw new IllegalArgumentException("COORDINATED_NATIVE_ROLE_REQUIRED");
        }

        try {
            UserResource user = keyCloak.realm(realm).users().get(userId);

            RoleRepresentation roleToAssign = keyCloak.realm(realm).roles().get(role).toRepresentation();

            user.roles().realmLevel().add(Collections.singletonList(roleToAssign));

        } catch (Exception e) {
            log.error(
                    "Failed to check role {} for user {}",
                    role,
                    userId,
                    e);

            throw new RuntimeException("Lỗi gọi API sang Keycloak: Không gán được Role", e);
        }
    }

    public boolean hasRole(String userId, String roleName) {
        try {
            UserResource userResource = keyCloak.realm(realm).users().get(userId);

            List<RoleRepresentation> assignedRoles = userResource.roles().realmLevel().listAll();

            return assignedRoles.stream()
                    .anyMatch(role -> role.getName().equalsIgnoreCase(roleName));

        } catch (Exception e) {
            log.error(
                    "Failed to check role {} for user {}",
                    roleName,
                    userId,
                    e);

            throw new RuntimeException("Lỗi gọi API sang Keycloak: Không gán được Role", e);
        }

    }

    public boolean realmRoleConfigured(String name) {
        if (!"STORE_STAFF".equals(name)) {
            throw new IllegalArgumentException("NATIVE_ROLE_CONTRACT_REQUIRED");
        }
            
        try {
            var role = keyCloak.realm(realm).roles().get(name).toRepresentation();
            return name.equals(role.getName());
        } catch (jakarta.ws.rs.NotFoundException ex) {
            return false;
        }
    }

    void setNativeStoreStaff(String userId, boolean required) {
        java.util.UUID.fromString(userId);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
            throw new IllegalStateException("KEYCLOAK_NETWORK_INSIDE_TRANSACTION_FORBIDDEN");
        var role = keyCloak.realm(realm).roles().get("STORE_STAFF").toRepresentation();
        if (!"STORE_STAFF".equals(role.getName()))
            throw new IllegalStateException("NATIVE_REALM_ROLE_CONTRACT_MISMATCH");
        var mapping = keyCloak.realm(realm).users().get(userId).roles().realmLevel();
        if (required)
            mapping.add(java.util.List.of(role));
        else
            mapping.remove(java.util.List.of(role));
    }
}
