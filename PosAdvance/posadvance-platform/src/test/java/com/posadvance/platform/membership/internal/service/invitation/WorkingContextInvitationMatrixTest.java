package com.posadvance.platform.membership.internal.service.invitation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders.ResolvedContext;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi.Branch;
import org.junit.jupiter.api.Test;

/** Ma trận mời theo WorkingContext (Commit 1/6), tests NOT_RUN phía Muse. */
class WorkingContextInvitationMatrixTest {
    private final Branch group = new Branch("group-1", null, null);
    private final Branch merchant = new Branch("group-1", "merchant-1", null);
    private final Branch store = new Branch("group-1", "merchant-1", "store-1");
    private final Branch siblingStore = new Branch("group-1", "merchant-1", "store-2");
    private final Branch foreignMerchant = new Branch("group-2", "merchant-2", null);

    @Test
    void groupContextInvitesWholeBranchOnly() {
        var context = new ResolvedContext("GROUP", "group-1", null, null, true);
        assertTrue(WorkingContextInvitationService.matrixAllows(context, "GROUP", group));
        assertTrue(WorkingContextInvitationService.matrixAllows(context, "MERCHANT", merchant));
        assertTrue(WorkingContextInvitationService.matrixAllows(context, "STORE", store));
        assertFalse(WorkingContextInvitationService.matrixAllows(context, "MERCHANT", foreignMerchant));
    }

    @Test
    void merchantContextInvitesMerchantAndOwnStoresOnly() {
        var context = new ResolvedContext("MERCHANT", "group-1", "merchant-1", null, true);
        assertFalse(WorkingContextInvitationService.matrixAllows(context, "GROUP", group));
        assertTrue(WorkingContextInvitationService.matrixAllows(context, "MERCHANT", merchant));
        assertTrue(WorkingContextInvitationService.matrixAllows(context, "STORE", siblingStore));
        assertFalse(WorkingContextInvitationService.matrixAllows(context, "MERCHANT", foreignMerchant));
    }

    @Test
    void storeContextInvitesOnlySelectedStore() {
        var context = new ResolvedContext("STORE", "group-1", "merchant-1", "store-1", true);
        assertTrue(WorkingContextInvitationService.matrixAllows(context, "STORE", store));
        assertFalse(WorkingContextInvitationService.matrixAllows(context, "STORE", siblingStore));
        assertFalse(WorkingContextInvitationService.matrixAllows(context, "MERCHANT", merchant));
        assertFalse(WorkingContextInvitationService.matrixAllows(context, "GROUP", group));
    }
}
