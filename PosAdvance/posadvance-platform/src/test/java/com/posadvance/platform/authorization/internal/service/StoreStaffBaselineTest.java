package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StoreStaffBaselineTest {
    @Test
    void baselineAppliesToExistingAndNewMembershipsThroughTheSameWorkingEvidence() {
        for (MembershipDomain domain : new MembershipDomain[] {MembershipDomain.MERCHANT, MembershipDomain.STORE}) {
            var actor = new CurrentActorContext("STORE", "subject", "member", "merchant",
                    domain.name() + "_STAFF", domain, "store", null, null, 0L, null, null, "issuer",
                    "ACTIVE", "binding", 0L, "group", "work", "role");
            var work = new WorkingContextView("work", "member", "store", "STORE", "STAFF", "role",
                    null, null, null, "WORKING", 0L);
            assertTrue(StoreStaffBaseline.eligible(actor, work, "store"));
            assertFalse(StoreStaffBaseline.eligible(actor, work, "other-store"));
        }
        assertTrue(StoreStaffBaseline.ACTIONS.contains("ORDER_CREATE"));
        assertTrue(StoreStaffBaseline.ACTIONS.contains("ORDER_READ_OWN"));
        assertFalse(StoreStaffBaseline.ACTIONS.contains("ORDER_READ_STORE"));
        assertFalse(StoreStaffBaseline.ACTIONS.contains("ORDER_READ"));
        assertFalse(StoreStaffBaseline.ACTIONS.contains("ORDER_PAYMENT_CONFIRM"));
        assertFalse(StoreStaffBaseline.ACTIONS.contains("PAYMENT_DIRECTORY"));
        assertFalse(StoreStaffBaseline.ACTIONS.contains("ORDER_DIRECTORY"));
        assertFalse(StoreStaffBaseline.ACTIONS.contains("PRICE_MANAGEMENT"));
    }
}
