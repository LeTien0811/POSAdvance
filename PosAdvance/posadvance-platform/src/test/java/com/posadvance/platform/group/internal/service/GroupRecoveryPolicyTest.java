package com.posadvance.platform.group.internal.service;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GroupRecoveryPolicyTest {
    @Test
    void recoveryFollowsTheActualSourceOfTheSuspension() {
        assertTrue(GroupStatusService.canRecover("OWNER", false));
        assertTrue(GroupStatusService.canRecover("OWNER", true));
        assertFalse(GroupStatusService.canRecover("SYSTEM", false));
        assertTrue(GroupStatusService.canRecover("SYSTEM", true));
        assertFalse(GroupStatusService.canRecover(null, false));
        assertFalse(GroupStatusService.canRecover(null, true));
    }
}
