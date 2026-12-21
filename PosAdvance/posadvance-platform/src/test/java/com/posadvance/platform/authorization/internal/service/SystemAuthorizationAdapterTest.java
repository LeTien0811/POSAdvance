package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.posadvance.platform.admin.api.AdminContracts;
import com.posadvance.platform.admin.api.SystemMembershipQueryApi;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.api.workspace.ViewActionCatalogue;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.entity.RolePermissionsAssignment;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Regression IAM-01 (NOT_RUN): SystemMembership canonical, stale token sau thu
 * hồi, thiếu Keycloak Role "System" chính xác và catalogue View/Action.
 */
class SystemAuthorizationAdapterTest {

    private final SystemMembershipQueryApi memberships = mock(SystemMembershipQueryApi.class);
    private final SystemRoleAssignmentApi assignments = mock(SystemRoleAssignmentApi.class);
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final PermissionRepository permissions = mock(PermissionRepository.class);
    private final SystemAuthorizationAdapter adapter = new SystemAuthorizationAdapter(
            memberships, assignments, roles, permissions);
    private final UUID membershipId = UUID.randomUUID();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(List<String> realmRoles) {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .issuer("https://issuer.example.test/realms/posadvance")
                .subject("system-user-1")
                .claim("realm_access", Map.of("roles", realmRoles))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }

    private AdminContracts.SystemMembershipView activeMembership() {
        return new AdminContracts.SystemMembershipView(membershipId, "system-user-1",
                "SYSTEM_ADMIN", "ACTIVE", 1L, Instant.now());
    }

    @Test
    void exactSystemRoleClaimIsCaseSensitive() {
        authenticate(List.of("System"));
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();
        assertEquals(true, SecurityUtils.hasExactKeycloakRole(jwt, "System"));
        assertEquals(false, SecurityUtils.hasExactKeycloakRole(jwt, "system"));
    }

    @Test
    void clientRoleNamedSystemDoesNotAuthorizeActiveSystemMembership() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "none")
                .issuer("https://issuer.example.test/realms/posadvance")
                .subject("system-user-1")
                .claim("resource_access", Map.of("other-client", Map.of("roles", List.of("System"))))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        when(memberships.activeByMembershipId(membershipId)).thenReturn(Optional.of(activeMembership()));

        assertThrows(BusinessException.class,
                () -> adapter.effectiveSystemPermissions("system-user-1", membershipId));
    }

    @Test
    void missingSystemClaimDeniesEvenWithActiveMembership() {
        authenticate(List.of("Merchant"));
        when(memberships.activeByMembershipId(membershipId)).thenReturn(Optional.of(activeMembership()));
        assertThrows(BusinessException.class,
                () -> adapter.effectiveSystemPermissions("system-user-1", membershipId));
    }

    @Test
    void revokedMembershipDeniesStaleToken() {
        authenticate(List.of("System"));
        when(memberships.activeByMembershipId(membershipId)).thenReturn(Optional.empty());
        assertThrows(BusinessException.class,
                () -> adapter.requireSystemPermission("system-user-1", membershipId,
                        "SYSTEM_MEMBER_MANAGEMENT", "SYSTEM", null));
    }

    @Test
    void otherSubjectCannotUseSystemMembership() {
        authenticate(List.of("System"));
        when(memberships.activeByMembershipId(membershipId)).thenReturn(Optional.of(activeMembership()));
        assertThrows(BusinessException.class,
                () -> adapter.effectiveSystemPermissions("other-user", membershipId));
    }

    @Test
    void effectiveSystemPermissionsIncludeFullMachineGrants() {
        authenticate(List.of("System"));
        when(memberships.activeByMembershipId(membershipId)).thenReturn(Optional.of(activeMembership()));
        BusinessRoles adminRole = new BusinessRoles();
        adminRole.setRoleId("system-admin");
        adminRole.setCode("SYSTEM_ADMIN");
        adminRole.setRoleScope("SYSTEM");
        adminRole.setOwnerScope("SYSTEM");
        adminRole.setStatus("ACTIVE");
        when(assignments.activeRoleIds(membershipId.toString())).thenReturn(List.of("system-admin"));
        when(roles.findAllById(List.of("system-admin"))).thenReturn(List.of(adminRole));

        Permissions availability = Permissions.builder()
                .permissionId("machine-availability-read")
                .code("machine.availability.read")
                .permissionScope(PermissionScope.MERCHANT)
                .grantClassification("REDELEGABLE")
                .status(RoleStatus.ACTIVE)
                .build();
        Permissions workerClaim = Permissions.builder()
                .permissionId("machine-worker-claim")
                .code("machine.worker.claim")
                .permissionScope(PermissionScope.SYSTEM)
                .grantClassification("SERVICE_ONLY")
                .status(RoleStatus.ACTIVE)
                .build();
        when(permissions.findActiveSystemLinksForRoles(
                List.of("system-admin"), RoleStatus.ACTIVE, PermissionScope.SYSTEM))
                .thenReturn(List.of(
                        RolePermissionsAssignment.builder()
                                .roleId("system-admin")
                                .permissionId(availability.getPermissionId())
                                .permission(availability)
                                .active(true)
                                .build(),
                        RolePermissionsAssignment.builder()
                                .roleId("system-admin")
                                .permissionId(workerClaim.getPermissionId())
                                .permission(workerClaim)
                                .active(true)
                                .build()));

        assertEquals(List.of("machine.availability.read", "machine.worker.claim"),
                adapter.effectiveSystemPermissions("system-user-1", membershipId));
    }

    @Test
    void catalogueOnlyPublishesGrantedViews() {
        var views = ViewActionCatalogue.systemViews(Set.of("machine.job.monitor", "SYSTEM_AUDIT_READ"));
        assertEquals(List.of("SYSTEM_AUDIT", "AI_JOBS"),
                views.stream().map(ViewActionCatalogue.View::id).toList());
        assertEquals(List.of(), ViewActionCatalogue.systemViews(Set.of("MERCHANT_OVERVIEW")));
        assertEquals(List.of("AI_ASSISTANT"),
                ViewActionCatalogue.merchantViews(Set.of("machine.conversation.use")).stream()
                        .map(ViewActionCatalogue.View::id).toList());
    }

    @Test
    void bootstrapRoleAssignmentEnforcesActiveMembershipAndCanonicalRolesOnly() {
        BusinessRoles adminRole = new BusinessRoles();
        adminRole.setRoleId("grad09-role-system-admin");
        adminRole.setCode("SYSTEM_ADMIN");
        adminRole.setRoleScope("SYSTEM");
        adminRole.setOwnerScope("SYSTEM");
        adminRole.setStatus("ACTIVE");

        when(roles.findByCodeAndRoleScope("SYSTEM_ADMIN", "SYSTEM")).thenReturn(Optional.of(adminRole));
        assertTrue(adapter.hasActiveSystemRole("SYSTEM_ADMIN"));
        assertFalse(adapter.hasActiveSystemRole("SYSTEM_AUDITOR"));

        // Chặn role không thuộc tập bootstrap được phép
        assertThrows(BusinessException.class,
                () -> adapter.assignInitialBootstrapSystemRole(membershipId, "GROUP_OWNER", "operator"));

        // Chặn khi membership không ở trạng thái ACTIVE
        when(memberships.activeByMembershipId(membershipId)).thenReturn(Optional.empty());
        assertThrows(BusinessException.class,
                () -> adapter.assignInitialBootstrapSystemRole(membershipId, "SYSTEM_ADMIN", "operator"));

        // Thành công khi membership ACTIVE và role SYSTEM/SYSTEM/ACTIVE tồn tại
        when(memberships.activeByMembershipId(membershipId)).thenReturn(Optional.of(activeMembership()));
        adapter.assignInitialBootstrapSystemRole(membershipId, "SYSTEM_ADMIN", "operator");
        verify(assignments).assign(membershipId.toString(), "grad09-role-system-admin", "operator");
    }

    @Test
    void soleLegalAdminRequiresCurrentRoleAssignmentAndNoOtherActiveHolder() {
        authenticate(List.of("System"));
        var canonical = mock(BusinessRoles.class);
        when(canonical.getOwnerScope()).thenReturn("SYSTEM");
        when(canonical.getStatus()).thenReturn("ACTIVE");
        when(canonical.getRoleId()).thenReturn("canonical-admin-role");
        when(roles.findByCodeAndRoleScope("SYSTEM_ADMIN", "SYSTEM")).thenReturn(Optional.of(canonical));
        when(memberships.activeByMembershipId(membershipId)).thenReturn(Optional.of(activeMembership()));
        UUID other = UUID.randomUUID();
        when(assignments.listActiveAssignmentMemberIds("canonical-admin-role"))
                .thenReturn(List.of(membershipId.toString(), other.toString()));
        when(memberships.activeByMembershipId(other)).thenReturn(Optional.empty());
        assertTrue(adapter.isSoleActiveSystemAdmin("system-user-1", membershipId));

        when(memberships.activeByMembershipId(other)).thenReturn(Optional.of(new AdminContracts.SystemMembershipView(
                other, "second-subject", "SYSTEM_OPERATOR", "ACTIVE", 1L, Instant.now())));
        assertFalse(adapter.isSoleActiveSystemAdmin("system-user-1", membershipId));
        when(assignments.listActiveAssignmentMemberIds("canonical-admin-role")).thenReturn(List.of());
        assertFalse(adapter.isSoleActiveSystemAdmin("system-user-1", membershipId));
    }
}
