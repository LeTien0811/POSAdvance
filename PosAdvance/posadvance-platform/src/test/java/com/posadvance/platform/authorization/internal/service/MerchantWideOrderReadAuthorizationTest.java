package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MerchantWideOrderReadAuthorizationTest {
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final MemberContextApi members = mock(MemberContextApi.class);
    private final PermissionQueryApi permissions = mock(PermissionQueryApi.class);
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final GroupQueryApi groups = mock(GroupQueryApi.class);
    private final AuthorizationApiImpl authorization = new AuthorizationApiImpl(actors, members, permissions, roles,
            mock(PermissionRepository.class), new RbacPolicy(), mock(EntityManager.class), branches,
            groups, mock(MerchantQueryApi.class),
            mock(com.posadvance.platform.admin.api.SystemMembershipQueryApi.class));

    @BeforeEach
    void branches() {
        when(branches.findActiveMerchantBranch("m")).thenReturn(Optional.of(new OrganizationBranchApi.Branch("g", "m", null)));
        when(branches.findActiveMerchantBranch("foreign")).thenReturn(Optional.of(new OrganizationBranchApi.Branch("other", "foreign", null)));
        when(branches.findActiveStoreBranch("a")).thenReturn(Optional.of(new OrganizationBranchApi.Branch("g", "m", "a")));
        when(branches.findActiveStoreBranch("b")).thenReturn(Optional.of(new OrganizationBranchApi.Branch("g", "m", "b")));
        when(groups.findById("g")).thenReturn(Optional.of(new GroupSummary("g", "Group", "Asia/Ho_Chi_Minh", "ACTIVE", 1L)));
    }

    private CurrentActorContext bind(String workingScope, MembershipDomain domain, String roleScope, String store) {
        String group = "GROUP".equals(workingScope) ? "g" : null;
        String place = "GROUP".equals(workingScope) ? "g" : "STORE".equals(workingScope) ? "a" : "m";
        var actor = new CurrentActorContext(workingScope, "sub", "member", "m", domain.name() + "_STAFF",
                domain, store, null, null, 1L, null, null, "realm", "ACTIVE", null, null,
                group, "work", "role");
        when(actors.current()).thenReturn(actor);
        when(members.findCurrentWorking(actor)).thenReturn(Optional.of(new WorkingContextView(
                "work", "member", place, workingScope, "STAFF", "role", LocalDate.of(2026, 1, 1),
                null, "Asia/Ho_Chi_Minh", "WORKING", 1L)));
        when(members.findOwnActiveRoleId(actor)).thenReturn(Optional.of("role"));
        when(roles.findById("role")).thenReturn(Optional.of(BusinessRoles.builder()
                .roleId("role").status("ACTIVE").roleScope(roleScope).initialRole(true).ownerScope("SYSTEM").build()));
        when(permissions.findOwnActivePermissions(actor)).thenReturn(List.of(PermissionsResponse.builder()
                .code("ORDER_READ").permissionScope(PermissionScope.STORE).status("ACTIVE").build()));
        return actor;
    }

    private com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto wide() {
        return authorization.authorize("ORDER_READ", "MERCHANT", "m", "m", null);
    }

    @Test void merchantMembershipWithStoreRoleCannotReadAllMerchantOrders() {
        bind("MERCHANT", MembershipDomain.MERCHANT, "STORE", "a");
        assertEquals("MERCHANT_SCOPE_DENIED", wide().reason());
        assertFalse(authorization.author("ORDER_READ", "MERCHANT", "m", null, "sub").allowed());
        assertTrue(authorization.authorize("ORDER_READ", "STORE", "a", "m", "a").allowed());
        assertFalse(authorization.authorize("ORDER_READ", "STORE", "b", "m", "b").allowed());
    }

    @Test void storeWorkingContextFromEitherInvitationDomainCannotReadAllOrders() {
        for (var domain : List.of(MembershipDomain.STORE, MembershipDomain.MERCHANT)) {
            bind("STORE", domain, "STORE", "a");
            assertFalse(wide().allowed());
            assertTrue(authorization.authorize("ORDER_READ", "STORE", "a", "m", "a").allowed());
        }
    }

    @Test void merchantRoleWithExplicitReadCanReadMerchantButNotForeignTenant() {
        var actor = bind("MERCHANT", MembershipDomain.MERCHANT, "MERCHANT", "a");
        assertTrue(wide().allowed());
        assertEquals("member", wide().membershipId());
        assertFalse(authorization.authorize("ORDER_READ", "MERCHANT", "foreign", "foreign", null).allowed());
        assertFalse(authorization.authorize("ORDER_READ", "MERCHANT", "foreign", "m", null).allowed());
        when(permissions.findOwnActivePermissions(actor)).thenReturn(List.of());
        assertFalse(wide().allowed());
    }

    @Test void groupWorkingContextNeedsMerchantOrGroupRoleAndExplicitGrant() {
        bind("GROUP", MembershipDomain.GROUP, "STORE", "a");
        assertFalse(wide().allowed());
        bind("GROUP", MembershipDomain.GROUP, "MERCHANT", "a");
        assertTrue(wide().allowed());
        bind("GROUP", MembershipDomain.GROUP, "GROUP", null);
        assertTrue(wide().allowed());
        assertFalse(authorization.authorize("ORDER_READ", "MERCHANT", "foreign", "foreign", null).allowed());
    }

    @Test void missingSelectedStoreDoesNotMakeStoreRoleMerchantWide() {
        bind("MERCHANT", MembershipDomain.MERCHANT, "STORE", null);
        assertFalse(wide().allowed());
        assertFalse(authorization.authorize("ORDER_READ", "STORE", "a", "m", "a").allowed());
    }

    @Test void broadReadStillRespectsOperationalShiftAndLiveRole() {
        var actor = bind("MERCHANT", MembershipDomain.MERCHANT, "MERCHANT", "a");
        var gate = mock(com.posadvance.platform.finance.api.shift.OperationalShiftGate.class);
        authorization.operationalShiftGate(gate);
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", wide().reason());
        when(gate.allows(actor, "a", false)).thenReturn(true);
        assertTrue(wide().allowed());
        when(members.findOwnActiveRoleId(actor)).thenReturn(Optional.empty());
        assertFalse(wide().allowed());
    }
}
