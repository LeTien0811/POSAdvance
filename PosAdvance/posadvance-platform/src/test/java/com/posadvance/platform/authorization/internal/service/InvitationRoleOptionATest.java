package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.entity.RolePermissionsAssignment;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.audit.RoleAuditRepository;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.authorization.internal.repository.role.MerchantRoleAssignmentRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Phương án A cho đích Store: PRESET_* hợp lệ, role dùng chung pool, hoặc
 * role riêng của chính Store đích; role riêng Store anh em bị chặn kể cả
 * actor Group. Tests NOT_RUN phía Muse.
 */
class InvitationRoleOptionATest {
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final PermissionRepository permissions = mock(PermissionRepository.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final GroupCapabilityApi capabilities = mock(GroupCapabilityApi.class);
    private final BusinessRoleQueryApiImpl queries = new BusinessRoleQueryApiImpl(
            roles, permissions, mock(RoleAuditRepository.class), mock(CurrentActorContextProvider.class),
            mock(MemberContextApi.class), mock(MemberQueryApi.class), mock(AuthorizationApi.class),
            mock(MerchantRoleAssignmentRepository.class), new RbacPolicy(), mock(EntityManager.class),
            branches, new CustomerRoleVisibility(branches), mock(MemberRoleImpactApi.class),
            mock(GroupQueryApi.class), mock(MerchantQueryApi.class), mock(StoreQueryApi.class), capabilities);
    private final CurrentActorContext groupManager = new CurrentActorContext("GROUP", "subject-1",
            "membership-1", null, "GROUP_STAFF", null, null, null, null, null, null, null, null, null, null,
            null, "group-1", "working-1", null);

    @BeforeEach
    void configure() {
        when(branches.findActiveStoreBranch("store-b")).thenReturn(
                Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", "store-b")));
        var permission = Permissions.builder().permissionId("permission-1").code("FIXTURE_PERMISSION")
                .permissionScope(PermissionScope.STORE).grantClassification("REDELEGABLE")
                .status(RoleStatus.ACTIVE).build();
        when(permissions.findLinksForRole("role-1")).thenReturn(List.of(RolePermissionsAssignment.builder()
                .roleId("role-1").permissionId("permission-1").permission(permission).active(true).build()));
    }

    private BusinessRoles poolRole(String createdScope, String createdSpaceId) {
        return BusinessRoles.builder().roleId("role-1").code("CUSTOM_STORE").roleScope("STORE")
                .status("ACTIVE").version(1L).initialRole(false).ownerScope("GROUP").ownerId("group-1")
                .createdScope(createdScope).createdSpaceId(createdSpaceId).build();
    }

    private void stub(BusinessRoles role) {
        when(roles.findActiveForMerchant("role-1", "merchant-1", "group-1")).thenReturn(Optional.of(role));
    }

    @Test
    void siblingStorePrivateRoleCannotBeAssignedToStoreB() {
        stub(poolRole("STORE", "store-a"));
        var ex = assertThrows(BusinessException.class,
                () -> queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void ownStoreAndSharedPoolRolesAreAssignable() {
        stub(poolRole("STORE", "store-b"));
        assertEquals("role-1", queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b").roleId());
        stub(poolRole("MERCHANT", "merchant-1"));
        assertEquals("role-1", queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b").roleId());
        stub(poolRole("GROUP", "group-1"));
        assertEquals("role-1", queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b").roleId());
        stub(poolRole(null, null));
        assertEquals("role-1", queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b").roleId());
    }

    @Test
    void storeTargetOnlyAcceptsPresetTemplates() {
        stub(BusinessRoles.builder().roleId("role-1").code("PRESET_CASHIER").roleScope("STORE")
                .status("ACTIVE").version(1L).initialRole(true).ownerScope("SYSTEM").build());
        assertEquals("role-1", queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b").roleId());
        stub(BusinessRoles.builder().roleId("role-1").code("STORE_STAFF").roleScope("STORE")
                .status("ACTIVE").version(1L).initialRole(true).ownerScope("SYSTEM").build());
        var ex = assertThrows(BusinessException.class,
                () -> queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }

    @Test
    void roleOutsidePoolIsNotFound() {
        when(roles.findActiveForMerchant("role-1", "merchant-1", "group-1")).thenReturn(Optional.empty());
        when(roles.findById("role-1")).thenReturn(Optional.empty());
        var ex = assertThrows(BusinessException.class,
                () -> queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void targetCapabilityMustBeSelected() {
        stub(poolRole("STORE", "store-b"));
        var permission = Permissions.builder().permissionId("permission-1").code("ORDER_READ")
                .permissionScope(PermissionScope.STORE).grantClassification("REDELEGABLE")
                .status(RoleStatus.ACTIVE).build();
        when(permissions.findLinksForRole("role-1")).thenReturn(List.of(RolePermissionsAssignment.builder()
                .roleId("role-1").permissionId("permission-1").permission(permission).active(true).build()));
        when(capabilities.state(eq("group-1"), eq("merchant-1"), eq("store-b"), any()))
                .thenReturn(new GroupCapabilityApi.CapabilityState(
                        GroupCapabilityApi.Capability.SALES, false, false, false, false));
        var ex = assertThrows(BusinessException.class,
                () -> queries.inspectInvitationRole(groupManager, "role-1", "STORE", "store-b"));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
    }
}
