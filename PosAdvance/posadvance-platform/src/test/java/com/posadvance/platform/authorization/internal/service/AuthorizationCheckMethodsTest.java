package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
 * Regression source cho checkStoreAccess/checkPermission/authorize/
 * checkPermissionForLocalTransaction (NOT_RUN, AUTH-10): permission ở
 * Merchant của mình không cấp quyền sang Merchant/Store tenant khác, actor
 * tự khai lệch subject bị từ chối. Mock in-memory, không database/mạng.
 */
class AuthorizationCheckMethodsTest {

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
        when(branches.findActiveStoreBranch("store-1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", "store-1")));
        when(branches.findActiveStoreBranch("store-2"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group-2", "merchant-2", "store-2")));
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
                PermissionsResponse.builder().code("ORDER_RECEIPT")
                        .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build()));
    }

    @Test
    void checkPermissionAllowsOwnMerchantAndDeniesOtherTenant() {
        assertTrue(authorization.checkPermission("merchant-1", "subject-1", "ORDER_RECEIPT").allowed());
        var foreign = authorization.checkPermission("merchant-2", "subject-1", "ORDER_RECEIPT");
        assertFalse(foreign.allowed());
        assertEquals("MERCHANT_SCOPE_DENIED", foreign.reason());
    }

    @Test
    void checkStoreAccessDeniesStoreOfOtherTenantAndWrongSubject() {
        var own = authorization.checkStoreAccess("subject-1", "store-1");
        assertTrue(own.allowed());
        assertEquals("merchant-1", own.merchantId());
        assertFalse(authorization.checkStoreAccess("subject-1", "store-2").allowed());
        assertFalse(authorization.checkStoreAccess("subject-khac", "store-1").allowed());
    }

    @Test
    void authorizeRequiresStoreInsideNamedMerchant() {
        assertTrue(authorization.authorize(
                "ORDER_RECEIPT", "ORDER", "order-1", "merchant-1", "store-1").allowed());
        assertFalse(authorization.authorize(
                "ORDER_RECEIPT", "ORDER", "order-1", "merchant-1", "store-2").allowed());
        assertFalse(authorization.authorize(
                "ORDER_RECEIPT", "ORDER", "order-1", "merchant-2", "store-2").allowed());
    }

    @Test
    void localTransactionDecisionCarriesIdAndRejectsForeignActor() {
        var decision = authorization.checkPermissionForLocalTransaction(merchantActor, "ORDER_RECEIPT");
        assertTrue(decision.allowed());
        assertNotNull(decision.decisionId());
        assertEquals("merchant-1", decision.merchantId());

        CurrentActorContext foreignActor = new CurrentActorContext(
                "MERCHANT", "subject-2", "member-2", "merchant-2", "MERCHANT_STAFF",
                null, null, null, null, null, null, null, null, "ACTIVE", null, null,
                null, "working-2", "role-2");
        assertFalse(authorization
                .checkPermissionForLocalTransaction(foreignActor, "ORDER_RECEIPT").allowed());
    }

    @Test
    void shiftGateBlocksGrantedPermissionOutsideShiftAndRespectsExemption() {
        var gate = mock(com.posadvance.platform.finance.api.shift.OperationalShiftGate.class);
        authorization.operationalShiftGate(gate);
        when(gate.allows(merchantActor, "store-1", false)).thenReturn(false);
        when(gate.allows(merchantActor, "store-1", true)).thenReturn(true);

        // Chưa được cấp quyền -> vẫn trả PERMISSION_DENIED trước
        var missing = authorization.authorize("POS_OPERATION", "STORE", "store-1", "merchant-1", "store-1");
        assertFalse(missing.allowed());
        assertEquals("PERMISSION_DENIED", missing.reason());

        // Có quyền nhưng chưa mở ca -> OPERATIONAL_SHIFT_REQUIRED
        var denied = authorization.authorize("ORDER_RECEIPT", "ORDER", "order-1", "merchant-1", "store-1");
        assertFalse(denied.allowed());
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", denied.reason());

        // Có OPERATIONAL_SHIFT_EXEMPT -> cho qua ngoài ca
        when(permissions.findOwnActivePermissions(merchantActor)).thenReturn(List.of(
                PermissionsResponse.builder().code("ORDER_RECEIPT")
                        .permissionScope(PermissionScope.MERCHANT).status("ACTIVE").build(),
                PermissionsResponse.builder().code(com.posadvance.platform.finance.api.shift.OperationalShiftGate.EXEMPT)
                        .permissionScope(PermissionScope.STORE).status("ACTIVE").build()));
        assertTrue(authorization.authorize("ORDER_RECEIPT", "ORDER", "order-1", "merchant-1", "store-1").allowed());
    }
}
