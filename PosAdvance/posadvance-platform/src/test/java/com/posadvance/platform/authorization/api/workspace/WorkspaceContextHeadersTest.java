package com.posadvance.platform.authorization.api.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** WC-03 commit 2: header ngữ cảnh, chống IDOR và leo thang cấp. */
class WorkspaceContextHeadersTest {

    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);

    private CurrentActorContext actor(String scope, String groupId, String merchantId, String storeId) {
        return new CurrentActorContext(scope, "subject", "membership", merchantId, "GROUP_OWNER",
                null, storeId, null, null, null, null, null, null, null, null, null,
                groupId, null, null);
    }

    private String codeOf(Runnable action) {
        return assertThrows(BusinessException.class, action::run).getMessage();
    }

    @Test
    void missingOrBlankHeadersDefaultToMembershipScope() {
        var resolved = WorkspaceContextHeaders.resolve(actor("GROUP", "g1", null, null), "  ", null, branches);
        assertEquals("GROUP", resolved.contextType());
        assertFalse(resolved.headerPresent());
    }

    @Test
    void halfHeaderAndCustomerSystemAreInvalid() {
        var group = actor("GROUP", "g1", null, null);
        assertEquals(WorkspaceContextHeaders.INVALID,
                codeOf(() -> WorkspaceContextHeaders.resolve(group, "STORE", " ", branches)));
        assertEquals(WorkspaceContextHeaders.INVALID,
                codeOf(() -> WorkspaceContextHeaders.resolve(group, "SYSTEM", "x", branches)));
        assertEquals(WorkspaceContextHeaders.INVALID,
                codeOf(() -> WorkspaceContextHeaders.resolve(actor("SYSTEM", null, null, null),
                        "MERCHANT", "m1", branches)));
    }

    @Test
    void groupOwnerInheritsChildMerchantAndStore() {
        when(branches.findActiveStoreBranch("s1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g1", "m1", "s1")));
        var resolved = WorkspaceContextHeaders.resolve(actor("GROUP", "g1", null, null),
                " store ", "s1", branches);
        assertEquals("STORE", resolved.contextType());
        assertEquals("m1", resolved.merchantId());
        assertEquals("g1", resolved.groupId());
    }

    @Test
    void escalationCrossBranchAndInactiveAreRevoked() {
        when(branches.findActiveMerchantBranch("m1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g1", "m1", null)));
        when(branches.findActiveMerchantBranch("m2"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g2", "m2", null)));
        when(branches.findActiveStoreBranch("s9")).thenReturn(Optional.empty());
        // Leo thang ngược lên cấp cha.
        assertEquals(WorkspaceContextHeaders.REVOKED, codeOf(() -> WorkspaceContextHeaders
                .resolve(actor("STORE", "g1", "m1", "s1"), "MERCHANT", "m1", branches)));
        // Chéo nhánh cùng cấp.
        assertEquals(WorkspaceContextHeaders.REVOKED, codeOf(() -> WorkspaceContextHeaders
                .resolve(actor("GROUP", "g1", null, null), "MERCHANT", "m2", branches)));
        // Đích không ACTIVE hoặc assignment đã thu hồi khiến nhánh biến mất.
        assertEquals(WorkspaceContextHeaders.REVOKED, codeOf(() -> WorkspaceContextHeaders
                .resolve(actor("GROUP", "g1", null, null), "STORE", "s9", branches)));
    }
}
