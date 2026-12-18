package com.posadvance.platform.IdentityProvisioning.service;

import java.util.Set;
import java.util.UUID;
import org.keycloak.representations.idm.UserRepresentation;

/**
 * Chính sách quản trị Realm Role được phép thao tác từ
 * IdentityProvisioningService (D08 / IAM-RBAC-04):
 * - Chỉ cho phép danh sách role nghiệp vụ đã duyệt; chặn tuyệt đối System,
 * realm-admin và mọi role ngoài danh sách.
 * - Cấp STAFF và các business role chỉ áp dụng cho tài khoản người thật (không
 * phải service account),
 * đang hoạt động và đã xác minh email.
 */
public final class ManagedRealmRolePolicy {
    public static final String ROLE_STAFF = "STAFF";

    public static final Set<String> MANAGED_REALM_ROLES = Set.of(
            ROLE_STAFF,
            "CUSTOMER",
            "GROUP_OWNER",
            "GROUP_STAFF",
            "MERCHANT_OWNER",
            "MERCHANT_STAFF",
            "STORE_STAFF");

    private ManagedRealmRolePolicy() {
    }

    public static void requireManagedRole(String roleName) {
        if (roleName == null || !MANAGED_REALM_ROLES.contains(roleName)) {
            throw new IllegalArgumentException("UNMANAGED_REALM_ROLE_FORBIDDEN");
        }
    }

    public static void requireEligibleHumanAccount(String expectedUserId, UserRepresentation user) {
        UUID.fromString(expectedUserId);
        if (user == null || !expectedUserId.equals(user.getId())) {
            throw new IllegalStateException("IDENTITY_USER_MISMATCH");
        }
        String username = user.getUsername();
        if (user.getServiceAccountClientId() != null
                || (username != null && username.startsWith("service-account-"))) {
            throw new IllegalArgumentException("SERVICE_ACCOUNT_MANAGED_ROLE_FORBIDDEN");
        }
        if (!Boolean.TRUE.equals(user.isEnabled())) {
            throw new IllegalStateException("DISABLED_USER_MANAGED_ROLE_FORBIDDEN");
        }
        if (!Boolean.TRUE.equals(user.isEmailVerified())) {
            throw new IllegalStateException("UNVERIFIED_EMAIL_MANAGED_ROLE_FORBIDDEN");
        }
    }
}
