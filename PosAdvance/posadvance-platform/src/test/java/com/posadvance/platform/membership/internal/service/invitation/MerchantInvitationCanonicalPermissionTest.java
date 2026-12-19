package com.posadvance.platform.membership.internal.service.invitation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MerchantInvitationCanonicalPermissionTest {
    private final ScopedPermissionApi permissions = mock(ScopedPermissionApi.class);
    private final MerchantStoreAssignmentApi bindings = mock(MerchantStoreAssignmentApi.class);
    private final MerchantQueryApi merchants = mock(MerchantQueryApi.class);
    private final BusinessRoleQueryApi roles = mock(BusinessRoleQueryApi.class);
    private final InvitationApprovalCommands commands = new InvitationApprovalCommands(
            mock(InvitationIssueService.class), roles, permissions, bindings, merchants,
            mock(StoreQueryApi.class), new ObjectMapper(), mock(MemberContextApi.class),
            mock(InvitationDraftRecords.class));
    private final CurrentActorContext owner =
            new CurrentActorContext("MERCHANT", "owner-subject", "membership-1", "merchant-1", "GROUP_OWNER");

    @Test
    void ownerWithExactCanonicalGrantsCanLoadMerchantCandidatesWithoutLegacyGrant() {
        when(permissions.allowed(owner, "MEMBERSHIP_INVITATION")).thenReturn(true);
        when(permissions.allowed(owner, "ROLE_ASSIGN")).thenReturn(true);
        when(merchants.findMerchantTimeZone("merchant-1")).thenReturn(Optional.of("Asia/Ho_Chi_Minh"));
        var merchantRole = new BusinessRoleQueryApi.InvitationCandidate("role-merchant", "Merchant Staff", "MERCHANT", 1L);
        var storeRole = new BusinessRoleQueryApi.InvitationCandidate("role-store", "Store Staff", "STORE", 1L);
        when(roles.invitationCandidates(owner, "MERCHANT", "merchant-1")).thenReturn(List.of(merchantRole, storeRole));

        var result = commands.candidates(owner, "MERCHANT", null);

        assertEquals("Asia/Ho_Chi_Minh", result.timeZoneId());
        assertEquals(List.of(merchantRole), result.roles());
        verify(permissions, never()).allowed(owner, "ROLE_ASSIGNMENT");
    }

    @Test
    void legacyGrantAloneCannotReplaceCanonicalAssignmentAuthority() {
        when(permissions.allowed(owner, "MEMBERSHIP_INVITATION")).thenReturn(true);
        when(permissions.allowed(owner, "ROLE_ASSIGNMENT")).thenReturn(true);

        assertThrows(BusinessException.class, () -> commands.candidates(owner, "MERCHANT", null));
        assertThrows(BusinessException.class, () -> commands.prepare("MERCHANT_INVITATION", "[]", owner));
        verifyNoInteractions(roles, merchants);
    }

    @Test
    void roleAssignmentWithoutInvitationAuthorityCannotReadCandidates() {
        when(permissions.allowed(owner, "ROLE_ASSIGN")).thenReturn(true);
        assertThrows(BusinessException.class, () -> commands.candidates(owner, "MERCHANT", null));
        verifyNoInteractions(roles, merchants);
    }

    @Test
    void groupTargetIsNotAcceptedByMerchantInvitationWorkflow() {
        when(permissions.allowed(owner, "MEMBERSHIP_INVITATION")).thenReturn(true);
        when(permissions.allowed(owner, "ROLE_ASSIGN")).thenReturn(true);
        assertThrows(BusinessException.class, () -> commands.candidates(owner, "GROUP", null));
        verifyNoInteractions(roles, merchants);
    }

    @Test
    void storeTargetWithoutVerifiedMerchantBindingIsRejected() {
        when(permissions.allowed(owner, "MEMBERSHIP_INVITATION")).thenReturn(true);
        when(permissions.allowed(owner, "ROLE_ASSIGN")).thenReturn(true);
        when(bindings.findActiveAssignmentByStoreId("foreign-store")).thenReturn(Optional.empty());
        assertThrows(BusinessException.class, () -> commands.candidates(owner, "STORE", "foreign-store"));
        verifyNoInteractions(roles, merchants);
    }

    @Test
    void nativeStoreActorCannotInviteMerchantStaffEvenWithMockedPermissions() {
        var actor = new CurrentActorContext("STORE", "store-subject", "membership-2", "merchant-1", "STORE_STAFF");
        when(permissions.allowed(actor, "MEMBERSHIP_INVITATION")).thenReturn(true);
        when(permissions.allowed(actor, "ROLE_ASSIGN")).thenReturn(true);
        assertThrows(BusinessException.class, () -> commands.candidates(actor, "MERCHANT", null));
        verifyNoInteractions(roles, merchants);
    }
}
