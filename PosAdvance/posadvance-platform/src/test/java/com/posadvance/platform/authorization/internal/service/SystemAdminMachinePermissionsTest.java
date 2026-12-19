package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * V5_148: actor SYSTEM giữ full machine.* đã gán cho SYSTEM_ADMIN, kể cả mã
 * scope MERCHANT; permission nghiệp vụ ngoài AI vẫn bị lọc khỏi miền hệ thống.
 */
class SystemAdminMachinePermissionsTest {

    @Test
    void ownActivePermissionsIncludeMachineMerchantScopeButNotOtherBusinessPermissions() {
        PermissionRepository permissions = mock(PermissionRepository.class);
        SystemRoleAssignmentApi systemAssignments = mock(SystemRoleAssignmentApi.class);
        PermissionQueryApiImpl query = new PermissionQueryApiImpl(
                permissions,
                mock(MemberContextApi.class),
                mock(CurrentActorContextProvider.class),
                mock(OrganizationBranchApi.class),
                systemAssignments,
                new RbacPolicy(),
                mock(CustomerRoleVisibility.class),
                mock(GroupCapabilityApi.class));

        CurrentActorContext actor = new CurrentActorContext(
                "SYSTEM", "system-user-1", "membership-1", null, "SYSTEM_ADMIN");
        when(systemAssignments.activeRoleIds("membership-1")).thenReturn(List.of("system-admin"));
        when(permissions.findActiveForRole("system-admin", RoleStatus.ACTIVE)).thenReturn(List.of(
                permission("machine.availability.read", PermissionScope.MERCHANT, "REDELEGABLE"),
                permission("machine.runtime.read", PermissionScope.SYSTEM, "SYSTEM_ONLY"),
                permission("PRODUCT_READ", PermissionScope.MERCHANT, "REDELEGABLE")));

        assertEquals(
                List.of("machine.availability.read", "machine.runtime.read"),
                query.findOwnActivePermissions(actor).stream()
                        .map(response -> response.getCode())
                        .toList());
    }

    private Permissions permission(String code, PermissionScope scope, String classification) {
        return Permissions.builder()
                .permissionId(code)
                .code(code)
                .resource("MACHINE")
                .action("READ")
                .permissionScope(scope)
                .grantClassification(classification)
                .status(RoleStatus.ACTIVE)
                .version(0L)
                .build();
    }
}
