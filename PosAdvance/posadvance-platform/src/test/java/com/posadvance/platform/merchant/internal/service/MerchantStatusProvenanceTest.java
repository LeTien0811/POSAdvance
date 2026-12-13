package com.posadvance.platform.merchant.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.posadvance.platform.common.context.CurrentActorContext;
import org.junit.jupiter.api.Test;

/** MER-04: chỉ nguồn đã đình chỉ mới khôi phục Merchant. NOT_RUN. */
class MerchantStatusProvenanceTest {
    @Test
    void reactivationRequiresSameSource() {
        assertTrue(MerchantStatusService.canReactivate("GROUP", "GROUP"));
        assertTrue(MerchantStatusService.canReactivate("MERCHANT_OWNER", "MERCHANT_OWNER"));
        assertFalse(MerchantStatusService.canReactivate("GROUP", "MERCHANT_OWNER"));
        assertFalse(MerchantStatusService.canReactivate("MERCHANT_OWNER", "GROUP"));
        assertFalse(MerchantStatusService.canReactivate(null, "GROUP"));
    }

    @Test
    void actorSourceComesFromVerifiedScopeOnly() {
        var groupActor = new CurrentActorContext("GROUP", "sub", "mem1", null, "GROUP_OWNER");
        assertEquals("GROUP", MerchantStatusService.actorSource(groupActor));
        var staff = new CurrentActorContext("MERCHANT", "sub", "mem2", "m1", "STAFF");
        assertNull(MerchantStatusService.actorSource(staff));
        assertNull(MerchantStatusService.actorSource(null));
    }
}
