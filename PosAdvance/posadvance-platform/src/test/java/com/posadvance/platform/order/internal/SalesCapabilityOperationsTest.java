package com.posadvance.platform.order.internal;

import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SalesCapabilityOperationsTest {

    @Test
    void readinessRequiresTheSelectedStoreInTheVerifiedBranch() {
        var branches = mock(OrganizationBranchApi.class);
        var sales = new SalesCapabilityOperations(null, null, branches);
        when(branches.findActiveStoreBranch("store-1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("group-1", "merchant-1", "store-1")));
        when(branches.findActiveStoreBranch("inactive-store")).thenReturn(Optional.empty());

        assertTrue(sales.readyUnderLock("group-1", "merchant-1", "store-1"));
        assertFalse(sales.readyUnderLock("group-2", "merchant-1", "store-1"));
        assertFalse(sales.readyUnderLock("group-1", "merchant-2", "store-1"));
        assertFalse(sales.readyUnderLock("group-1", "merchant-1", "inactive-store"));
    }
}
