package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.group.api.GroupQueryApi;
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

/**
 * AUTH-10 regression source (NOT_RUN): possessing a permission code must never
 * authorize a Group/Merchant/Store resource outside the actor's verified branch.
 * In-memory mocks only; no database, Keycloak or network.
 */
class AuthorizationResourceScopeTest {
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final MemberContextApi memberContext = mock(MemberContextApi.class);
    private final PermissionQueryApi permissions = mock(PermissionQueryApi.class);
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final AuthorizationApiImpl authorization = new AuthorizationApiImpl(
            actors, memberContext, permissions, roles, mock(PermissionRepository.class),
            new RbacPolicy(), mock(EntityManager.class), branches,
            mock(GroupQueryApi.class), mock(MerchantQueryApi.class),
            mock(com.posadvance.platform.admin.api.SystemMembershipQueryApi.class));

    private final CurrentActorContext merchantActor = new CurrentActorContext(
            "MERCHANT", "subject-1", "member-1", "merchant-1", "MERCHANT_STAFF",
            null, null, null, null, null, null, null, null, "ACTIVE", null, null,
            null, "working-1", "role-1");

    @BeforeEach
    void setUp() {
        when(actors.current()).thenReturn(merchantActor);
        when(branches.findActiveMerchantBranch("merchant-1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", null)));
        when(branches.findActiveMerchantBranch("merchant-2"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group-2", "merchant-2", null)));
        when(memberContext.findCurrentWorking(merchantActor)).thenReturn(Optional.of(
                new WorkingContextView("working-1", "member-1", "merchant-1", "MERCHANT",
                        "STAFF", "role-1", LocalDate.of(2026, 1, 1), null, "Asia/Ho_Chi_Minh",
                        "WORKING", 1L)));
        when(memberContext.findOwnActiveRoleId(merchantActor)).thenReturn(Optional.of("role-1"));
        BusinessRoles role = mock(BusinessRoles.class);
        when(role.getStatus()).thenReturn("ACTIVE");
        when(role.isInitialRole()).thenReturn(false);
        when(role.getOwnerScope()).thenReturn("GROUP");
        when(role.getOwnerId()).thenReturn("group-1");
        when(roles.findById("role-1")).thenReturn(Optional.of(role));
        when(permissions.findOwnActivePermissions(merchantActor)).thenReturn(List.of(
                PermissionsResponse.builder().code("GROUP_MANAGEMENT")
                        .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build(),
                PermissionsResponse.builder().code("SUPPLIER_DIRECTORY")
                        .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build(),
                PermissionsResponse.builder().code("CUSTOMER_DIRECTORY")
                        .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build(),
                PermissionsResponse.builder().code("UOM_READ")
                        .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build()));
    }

    @Test
    void ownMerchantResourceIsAllowed() {
        var decision = authorization.author(
                "GROUP_MANAGEMENT", "MERCHANT", "merchant-1", null, "subject-1");
        assertTrue(decision.isAllowed());
    }

    @Test
    void otherMerchantResourceIsDeniedDespitePermission() {
        var decision = authorization.author(
                "GROUP_MANAGEMENT", "MERCHANT", "merchant-2", null, "subject-1");
        assertFalse(decision.isAllowed());
        assertEquals("RESOURCE_SCOPE_DENIED", decision.reason());
    }

    @Test
    void otherGroupResourceIsDeniedDespitePermission() {
        var decision = authorization.author(
                "GROUP_MANAGEMENT", "GROUP", "group-2", null, "subject-1");
        assertFalse(decision.isAllowed());
        assertEquals("RESOURCE_SCOPE_DENIED", decision.reason());
    }

    @Test
    void missingPermissionIsDenied() {
        var decision = authorization.author(
                "ROLE_MANAGEMENT", "MERCHANT", "merchant-1", null, "subject-1");
        assertFalse(decision.isAllowed());
        assertEquals("PERMISSION_DENIED", decision.reason());
    }

    @Test
    void unknownResourceTypeIsDeniedDespitePermission() {
        var decision = authorization.author(
                "GROUP_MANAGEMENT", "UNKNOWN_RESOURCE", "resource-1", null, "subject-1");
        assertFalse(decision.isAllowed());
        assertEquals("RESOURCE_SCOPE_DENIED", decision.reason());
    }

    @Test
    void blankOrNullResourceTypeIsDeniedDespitePermission() {
        assertFalse(authorization.author(
                "GROUP_MANAGEMENT", null, "merchant-1", null, "subject-1").isAllowed());
        assertFalse(authorization.author(
                "GROUP_MANAGEMENT", "  ", "merchant-1", null, "subject-1").isAllowed());
    }

    @Test
    void knownNonOrganizationResourceTypeKeepsPermissionOnlyBehavior() {
        var decision = authorization.author(
                "GROUP_MANAGEMENT", "ROLE", null, null, "subject-1");
        assertTrue(decision.isAllowed());
    }

    @Test
    void uomResourceTypeIsAuthorizedByPermissionNotResourceScope() {
        // Hoi quy Dot 3A: MerchantUnitController dung resourceType UOM;
        // thieu trong KNOWN_NON_ORGANIZATION_RESOURCE_TYPES thi moi request
        // /units/manage bi RESOURCE_SCOPE_DENIED du GROUP_OWNER da co grant.
        assertTrue(authorization.author(
                "UOM_READ", "UOM", null, null, "subject-1").isAllowed());
        var denied = authorization.author(
                "UOM_MANAGE", "UOM", null, null, "subject-1");
        assertFalse(denied.isAllowed());
        assertEquals("PERMISSION_DENIED", denied.reason());
    }

    @Test
    void systemProductResourceTypeIsRegisteredNotResourceScopeDenied() {
        // Hoi quy Dot 3B Commit 2b: SystemProductController/Media SYSTEM
        // dung resourceType SYSTEM_PRODUCT; thieu dang ky trong
        // KNOWN_NON_ORGANIZATION_RESOURCE_TYPES thi bi
        // RESOURCE_SCOPE_DENIED truoc ca kiem tra quyen. Actor Merchant
        // khong co SYSTEM_PRODUCT_* (SYSTEM_ONLY) nen PERMISSION_DENIED.
        var denied = authorization.author(
                "SYSTEM_PRODUCT_READ", "SYSTEM_PRODUCT", "template-1", null, "subject-1");
        assertFalse(denied.isAllowed());
        assertEquals("PERMISSION_DENIED", denied.reason());
    }

    @Test
    void supplierAndCustomerResourceTypesAreAuthorizedWithinMerchantBranch() {
        assertTrue(authorization.author(
                "SUPPLIER_DIRECTORY", "SUPPLIER", null, null, "subject-1").isAllowed());
        assertTrue(authorization.author(
                "CUSTOMER_DIRECTORY", "CUSTOMER", null, null, "subject-1").isAllowed());
        var denied = authorization.author(
                "SUPPLIER_OPERATION", "SUPPLIER", null, null, "subject-1");
        assertFalse(denied.isAllowed());
        assertEquals("PERMISSION_DENIED", denied.reason());
    }
}
