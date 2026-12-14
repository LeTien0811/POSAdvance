package com.posadvance.platform.admin.internal.application;

/**
 * Cổng xác minh trực tiếp trạng thái danh tính con người trên Keycloak Realm trước khi bootstrap.
 * Phải gọi từ ngoài DB transaction và đọc trực tiếp từ Keycloak Admin API (không tin tham số caller).
 */
public interface SystemBootstrapIdentityVerifier {

    VerifiedBootstrapIdentity verifyLiveIdentity(String targetKeycloakUserId);

    record VerifiedBootstrapIdentity(
            String realm,
            String keycloakUserId,
            String username,
            String email,
            boolean enabled,
            boolean emailVerified,
            boolean serviceAccount,
            boolean exactSystemRoleAssigned,
            boolean exactStaffRoleAssigned,
            boolean realmAdminRoleAssigned) {}
}
