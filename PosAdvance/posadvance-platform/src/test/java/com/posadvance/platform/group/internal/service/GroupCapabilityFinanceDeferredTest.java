package com.posadvance.platform.group.internal.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** QA-FIX-01: FINANCE Selected chưa Enabled/Readiness thì chưa Effective. */
class GroupCapabilityFinanceDeferredTest {
    @Test
    void selectedFinanceWithoutMoneyAccountIsNotEffective() {
        assertFalse(GroupCapabilityLifecycle.effective(true, false, false, true));
        assertFalse(GroupCapabilityLifecycle.effective(true, true, false, true));
        assertTrue(GroupCapabilityLifecycle.effective(true, true, true, true));
    }
}
