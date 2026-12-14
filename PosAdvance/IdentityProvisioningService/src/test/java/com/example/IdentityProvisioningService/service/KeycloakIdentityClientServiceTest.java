package com.example.IdentityProvisioningService.service;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KeycloakIdentityClientServiceTest {
    @Test
    void observesOnlyAnExactRealmRole() {
        var keycloak = mock(Keycloak.class, RETURNS_DEEP_STUBS);
        var client = new KeycloakIdentityClientService(keycloak);
        ReflectionTestUtils.setField(client, "realm", "demo");
        var mappings = keycloak.realm("demo").users().get("user").roles().realmLevel();

        when(mappings.listAll()).thenReturn(List.of(role("store_staff", false), role("STORE_STAFF", true)));
        assertFalse(client.hasRole("user", "STORE_STAFF"));

        when(mappings.listAll()).thenReturn(List.of(role("STORE_STAFF", false)));
        assertTrue(client.hasRole("user", "STORE_STAFF"));
    }

    @Test
    void issuesAndRevokesManagedRolesForVerifiedHumanUserOnly() {
        String userId = UUID.randomUUID().toString();
        var keycloak = mock(Keycloak.class, RETURNS_DEEP_STUBS);
        var client = new KeycloakIdentityClientService(keycloak);
        ReflectionTestUtils.setField(client, "realm", "BanHangSo");

        var staffRole = role("STAFF", false);
        var groupOwnerRole = role("GROUP_OWNER", false);
        when(keycloak.realm("BanHangSo").users().get(userId).toRepresentation())
                .thenReturn(humanUser(userId, "owner.demo", true, true, null));
        when(keycloak.realm("BanHangSo").roles().get("STAFF").toRepresentation()).thenReturn(staffRole);
        when(keycloak.realm("BanHangSo").roles().get("GROUP_OWNER").toRepresentation()).thenReturn(groupOwnerRole);

        var realmLevel = keycloak.realm("BanHangSo").users().get(userId).roles().realmLevel();
        when(realmLevel.listAll()).thenReturn(List.of(staffRole));
        assertTrue(client.issueHumanStaffRole(userId));
        verify(realmLevel).add(List.of(staffRole));

        when(realmLevel.listAll()).thenReturn(List.of());
        assertFalse(client.setManagedRealmRole(userId, "GROUP_OWNER", false));
        verify(realmLevel).remove(List.of(groupOwnerRole));
    }

    @Test
    void rejectsServiceAccountsUnverifiedEmailsAndDisabledUsers() {
        String userId = UUID.randomUUID().toString();
        var keycloak = mock(Keycloak.class, RETURNS_DEEP_STUBS);
        var client = new KeycloakIdentityClientService(keycloak);
        ReflectionTestUtils.setField(client, "realm", "BanHangSo");

        // Service account qua serviceAccountClientId
        when(keycloak.realm("BanHangSo").users().get(userId).toRepresentation())
                .thenReturn(humanUser(userId, "posadvance-worker", true, true, "posadvance-worker"));
        var ex1 = assertThrows(IllegalArgumentException.class, () -> client.issueHumanStaffRole(userId));
        assertEquals("SERVICE_ACCOUNT_MANAGED_ROLE_FORBIDDEN", ex1.getMessage());

        // Service account qua prefix username
        when(keycloak.realm("BanHangSo").users().get(userId).toRepresentation())
                .thenReturn(humanUser(userId, "service-account-gateway", true, true, null));
        var ex2 = assertThrows(IllegalArgumentException.class, () -> client.issueHumanStaffRole(userId));
        assertEquals("SERVICE_ACCOUNT_MANAGED_ROLE_FORBIDDEN", ex2.getMessage());

        // Email chưa xác minh
        when(keycloak.realm("BanHangSo").users().get(userId).toRepresentation())
                .thenReturn(humanUser(userId, "new.user", true, false, null));
        var ex3 = assertThrows(IllegalStateException.class, () -> client.issueHumanStaffRole(userId));
        assertEquals("UNVERIFIED_EMAIL_MANAGED_ROLE_FORBIDDEN", ex3.getMessage());

        // Tài khoản bị vô hiệu hóa
        when(keycloak.realm("BanHangSo").users().get(userId).toRepresentation())
                .thenReturn(humanUser(userId, "disabled.user", false, true, null));
        var ex4 = assertThrows(IllegalStateException.class, () -> client.issueHumanStaffRole(userId));
        assertEquals("DISABLED_USER_MANAGED_ROLE_FORBIDDEN", ex4.getMessage());

        verify(keycloak.realm("BanHangSo").users().get(userId).roles().realmLevel(), never()).add(anyList());
    }

    @Test
    void rejectsUnmanagedPrivilegedRolesAndActiveTransactions() {
        String userId = UUID.randomUUID().toString();
        var keycloak = mock(Keycloak.class, RETURNS_DEEP_STUBS);
        var client = new KeycloakIdentityClientService(keycloak);
        ReflectionTestUtils.setField(client, "realm", "BanHangSo");

        for (String forbidden : List.of("System", "realm-admin", "admin", "default-roles-banhangso", "CUSTOM_ROLE")) {
            var ex = assertThrows(IllegalArgumentException.class,
                    () -> client.setManagedRealmRole(userId, forbidden, true));
            assertEquals("UNMANAGED_REALM_ROLE_FORBIDDEN", ex.getMessage());
        }

        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            var txEx = assertThrows(IllegalStateException.class, () -> client.issueHumanStaffRole(userId));
            assertEquals("KEYCLOAK_NETWORK_INSIDE_TRANSACTION_FORBIDDEN", txEx.getMessage());
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    private RoleRepresentation role(String name, boolean clientRole) {
        var representation = new RoleRepresentation();
        representation.setName(name);
        representation.setClientRole(clientRole);
        return representation;
    }

    private UserRepresentation humanUser(
            String id, String username, boolean enabled, boolean emailVerified, String serviceAccountClientId) {
        var user = new UserRepresentation();
        user.setId(id);
        user.setUsername(username);
        user.setEnabled(enabled);
        user.setEmailVerified(emailVerified);
        user.setServiceAccountClientId(serviceAccountClientId);
        return user;
    }
}
