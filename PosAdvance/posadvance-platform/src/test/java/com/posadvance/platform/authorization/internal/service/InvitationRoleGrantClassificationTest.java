package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.entity.RolePermissionsAssignment;
import com.posadvance.platform.authorization.internal.repository.audit.RoleAuditRepository;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.authorization.internal.repository.role.MerchantRoleAssignmentRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InvitationRoleGrantClassificationTest {
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final PermissionRepository permissions = mock(PermissionRepository.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final BusinessRoleQueryApiImpl queries = new BusinessRoleQueryApiImpl(
            roles, permissions, mock(RoleAuditRepository.class), mock(CurrentActorContextProvider.class),
            mock(MemberContextApi.class), mock(MemberQueryApi.class), mock(AuthorizationApi.class),
            mock(MerchantRoleAssignmentRepository.class), new RbacPolicy(), mock(EntityManager.class), branches);
    private final CurrentActorContext owner =
            new CurrentActorContext("MERCHANT", "owner-subject", "owner", "merchant-1", "GROUP_OWNER");
    private final CurrentActorContext manager =
            new CurrentActorContext("MERCHANT", "manager-subject", "manager", "merchant-1", "MERCHANT_STAFF");

    @BeforeEach
    void configureActiveRole() {
        when(branches.findActiveMerchantBranch("merchant-1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", null)));
        var role = BusinessRoles.builder().roleId("role-1").code("PRESET_FIXTURE")
                .roleScope("MERCHANT").status("ACTIVE").version(1L).initialRole(true).ownerScope("SYSTEM").build();
        when(roles.findActiveForMerchant("role-1", "merchant-1", "group-1")).thenReturn(Optional.of(role));
    }

    private void grant(String classification) {
        var permission = Permissions.builder().permissionId("permission-1").code("FIXTURE_PERMISSION")
                .permissionScope(PermissionScope.MERCHANT).grantClassification(classification).build();
        when(permissions.findLinksForRole("role-1")).thenReturn(List.of(RolePermissionsAssignment.builder()
                .roleId("role-1").permissionId("permission-1").permission(permission).active(true).build()));
    }

    @Test
    void redelegableRoleRemainsAssignableWithinScope() {
        grant("REDELEGABLE");
        assertEquals("role-1", queries.inspectInvitationRole(manager, "role-1", "MERCHANT").roleId());
    }

    @Test
    void protectedPermissionRequiresVerifiedOwnerForIndirectGrant() {
        grant("PROTECTED");
        assertThrows(BusinessException.class, () -> queries.inspectInvitationRole(manager, "role-1", "MERCHANT"));
        assertEquals("role-1", queries.inspectInvitationRole(owner, "role-1", "MERCHANT").roleId());
    }

    @Test
    void unclassifiedAndNonHumanGrantsFailClosedEvenForOwner() {
        for (String classification : new String[]{null, "SERVICE_ONLY", "SYSTEM_ONLY"}) {
            grant(classification);
            assertThrows(BusinessException.class, () -> queries.inspectInvitationRole(owner, "role-1", "MERCHANT"));
        }
    }

    @Test
    void merchantInvitationCannotAssignGroupRole() {
        grant("REDELEGABLE");
        when(roles.findActiveForMerchant("role-1", "merchant-1", "group-1"))
                .thenReturn(Optional.of(BusinessRoles.builder().roleId("role-1").code("GROUP_FIXTURE")
                        .roleScope("GROUP").status("ACTIVE").version(1L).build()));
        assertThrows(BusinessException.class, () -> queries.inspectInvitationRole(owner, "role-1", "MERCHANT"));
    }

    @Test
    void ownerRoleCannotBeAssignedThroughInvitation() {
        grant("REDELEGABLE");
        when(roles.findActiveForMerchant("role-1", "merchant-1", "group-1"))
                .thenReturn(Optional.of(BusinessRoles.builder().roleId("role-1").code("GROUP_OWNER")
                        .roleScope("MERCHANT").status("ACTIVE").version(1L).build()));
        assertThrows(BusinessException.class, () -> queries.inspectInvitationRole(owner, "role-1", "MERCHANT"));
    }
}
