package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Canonical authorization contract exercised with offline mocks. */
class AuthoritativeMembershipRbacTest {
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final MemberContextApi members = mock(MemberContextApi.class);
    private final PermissionQueryApi permissions = mock(PermissionQueryApi.class);
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final AuthorizationApiImpl authorization = new AuthorizationApiImpl(actors, members, permissions, roles,
            mock(PermissionRepository.class), new RbacPolicy(), mock(EntityManager.class), branches,
            mock(GroupQueryApi.class), mock(MerchantQueryApi.class),
            mock(com.posadvance.platform.admin.api.SystemMembershipQueryApi.class));
    private final CurrentActorContext owner = new CurrentActorContext("MERCHANT", "user", "member", "merchant",
            "MERCHANT_OWNER", MembershipDomain.MERCHANT, null, null, null, 1L, "old-assignment", 1L,
            "realm", "ACTIVE", null, null, null, "work", "role");
    private final WorkingContextView work = new WorkingContextView("work", "member", "merchant", "MERCHANT", "OWNER",
            "role", LocalDate.of(2026, 1, 1), null, "Asia/Ho_Chi_Minh", "WORKING", 1L);

    @Test void legacyOwnerContextCannotSupplyMissingCanonicalWork() {
        when(actors.current()).thenReturn(owner);
        when(members.findOwnActiveRoleId(owner)).thenReturn(Optional.of("role"));
        assertFalse(authorization.author("STORE_DIRECTORY", "STORE", null, null, "user").isAllowed());
        verifyNoInteractions(permissions, roles);
    }

    @Test void mismatchedCanonicalRoleCannotAuthorize() {
        when(actors.current()).thenReturn(owner);
        when(members.findCurrentWorking(owner)).thenReturn(Optional.of(work));
        when(members.findOwnActiveRoleId(owner)).thenReturn(Optional.of("different-role"));
        assertFalse(authorization.author("STORE_DIRECTORY", "STORE", null, null, "user").isAllowed());
        verifyNoInteractions(permissions, roles);
    }

    @Test void foreignStoreIsDeniedBeforeRoleLookup() {
        when(actors.current()).thenReturn(owner);
        when(branches.findActiveStoreBranch("foreign-store"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("other-group", "other-merchant", "foreign-store")));
        assertFalse(authorization.author("STORE_DIRECTORY", "STORE", null, "foreign-store", "user").isAllowed());
        verifyNoInteractions(members, roles, permissions);
    }

    @Test void ownerNeedsExplicitPermissionFromCanonicalRole() {
        when(actors.current()).thenReturn(owner);
        when(members.findCurrentWorking(owner)).thenReturn(Optional.of(work));
        when(members.findOwnActiveRoleId(owner)).thenReturn(Optional.of("role"));
        when(branches.findActiveMerchantBranch("merchant"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(null, "merchant", null)));
        var role = mock(BusinessRoles.class);
        when(roles.findById("role")).thenReturn(Optional.of(role));
        when(role.getStatus()).thenReturn("ACTIVE");
        when(role.isInitialRole()).thenReturn(true);
        when(role.getOwnerScope()).thenReturn("SYSTEM");
        when(permissions.findOwnActivePermissions(owner))
                .thenReturn(List.of(PermissionsResponse.builder().code("STORE_DIRECTORY").build()));

        assertTrue(authorization.author("STORE_DIRECTORY", "STORE", null, null, "user").isAllowed());
        assertFalse(authorization.author("ROLE_MANAGEMENT", "ROLE", null, null, "user").isAllowed());
    }
}
