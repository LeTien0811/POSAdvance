package com.posadvance.platform.membership.internal.accountstatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Action;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Transition;

/** Unit test máy trạng thái + validation khóa/đình chỉ (commit 2/4). */
class MemberAccountStatusEngineTest {

    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");
    private static final Instant UNTIL = NOW.plus(Duration.ofDays(7));

    @Test
    void lockFromActiveSuspendedAndLifecycle() {
        Transition fromActive = MemberAccountStatusEngine.decide(
                Action.LOCK, "ACTIVE", null, null, null);
        assertFalse(fromActive.noop());
        assertEquals("INACTIVE", fromActive.toStatus());
        assertEquals("ADMIN_LOCK", fromActive.toOrigin());
        assertEquals("ACCOUNT_LOCK", fromActive.auditAction());
        assertTrue(fromActive.revokeSessions());

        Transition fromSuspended = MemberAccountStatusEngine.decide(
                Action.LOCK, "SUSPENDED", null, UNTIL, null);
        assertEquals("INACTIVE", fromSuspended.toStatus());
        assertNull(fromSuspended.toSuspendedUntil());
        assertTrue(fromSuspended.revokeSessions());

        // Nâng mức INACTIVE vòng đời lên ADMIN_LOCK vẫn là chuyển đổi thật.
        Transition fromLifecycle = MemberAccountStatusEngine.decide(
                Action.LOCK, "INACTIVE", "LIFECYCLE", null, null);
        assertFalse(fromLifecycle.noop());
        assertEquals("ADMIN_LOCK", fromLifecycle.toOrigin());
    }

    @Test
    void lockAlreadyAdminLockedIsNoop() {
        Transition t = MemberAccountStatusEngine.decide(
                Action.LOCK, "INACTIVE", "ADMIN_LOCK", null, null);
        assertTrue(t.noop());
        assertNull(t.auditAction());
        assertFalse(t.revokeSessions());
    }

    @Test
    void unlockOnlyFromAdminLock() {
        Transition t = MemberAccountStatusEngine.decide(
                Action.UNLOCK, "INACTIVE", "ADMIN_LOCK", null, null);
        assertEquals("ACTIVE", t.toStatus());
        assertNull(t.toOrigin());
        assertEquals("ACCOUNT_UNLOCK", t.auditAction());
        assertFalse(t.revokeSessions());

        assertTrue(MemberAccountStatusEngine.decide(
                Action.UNLOCK, "ACTIVE", null, null, null).noop());
        assertConflict(() -> MemberAccountStatusEngine.decide(
                Action.UNLOCK, "INACTIVE", "LIFECYCLE", null, null));
        assertConflict(() -> MemberAccountStatusEngine.decide(
                Action.UNLOCK, "SUSPENDED", null, UNTIL, null));
    }

    @Test
    void suspendFromActiveAndExtendWhileSuspended() {
        Transition t = MemberAccountStatusEngine.decide(
                Action.SUSPEND, "ACTIVE", null, null, UNTIL);
        assertEquals("SUSPENDED", t.toStatus());
        assertEquals(UNTIL, t.toSuspendedUntil());
        assertEquals("ACCOUNT_SUSPEND", t.auditAction());
        assertTrue(t.revokeSessions());

        Instant later = UNTIL.plus(Duration.ofDays(3));
        Transition extend = MemberAccountStatusEngine.decide(
                Action.SUSPEND, "SUSPENDED", null, UNTIL, later);
        assertFalse(extend.noop());
        assertEquals(later, extend.toSuspendedUntil());
        assertFalse(extend.revokeSessions());

        // Gia hạn đúng mốc hiện tại là no-op.
        assertTrue(MemberAccountStatusEngine.decide(
                Action.SUSPEND, "SUSPENDED", null, UNTIL, UNTIL).noop());
        // Đình chỉ member đang khóa: 409, mở khóa trước.
        assertConflict(() -> MemberAccountStatusEngine.decide(
                Action.SUSPEND, "INACTIVE", "ADMIN_LOCK", null, UNTIL));
        assertConflict(() -> MemberAccountStatusEngine.decide(
                Action.SUSPEND, "INACTIVE", "LIFECYCLE", null, UNTIL));
    }

    @Test
    void unsuspendOnlyFromSuspended() {
        Transition t = MemberAccountStatusEngine.decide(
                Action.UNSUSPEND, "SUSPENDED", null, UNTIL, null);
        assertEquals("ACTIVE", t.toStatus());
        assertNull(t.toSuspendedUntil());
        assertEquals("ACCOUNT_UNSUSPEND", t.auditAction());

        assertTrue(MemberAccountStatusEngine.decide(
                Action.UNSUSPEND, "ACTIVE", null, null, null).noop());
        assertConflict(() -> MemberAccountStatusEngine.decide(
                Action.UNSUSPEND, "INACTIVE", "ADMIN_LOCK", null, null));
    }

    @Test
    void reasonTrimAndLength() {
        assertEquals("vi pham", MemberAccountStatusEngine.requireReason("  vi pham  "));
        assertEquals("x".repeat(500),
                MemberAccountStatusEngine.requireReason("x".repeat(500)));
        for (String bad : new String[] {null, "", "   ", "x".repeat(501)}) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> MemberAccountStatusEngine.requireReason(bad));
            assertEquals("MEMBER_REASON_REQUIRED", ex.getErrorCode());
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        }
    }

    @Test
    void suspendedUntilMustBeFutureWithinNinetyDays() {
        assertEquals(UNTIL, MemberAccountStatusEngine.requireSuspendedUntil(UNTIL, NOW));
        assertEquals(NOW.plus(Duration.ofDays(90)),
                MemberAccountStatusEngine.requireSuspendedUntil(
                        NOW.plus(Duration.ofDays(90)), NOW));
        for (Instant bad : new Instant[] {null, NOW, NOW.minusSeconds(1),
                NOW.plus(Duration.ofDays(90)).plusSeconds(1)}) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> MemberAccountStatusEngine.requireSuspendedUntil(bad, NOW));
            assertEquals("MEMBER_SUSPEND_UNTIL_INVALID", ex.getErrorCode());
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        }
    }

    @Test
    void statusReasonTruncatedTo64() {
        assertEquals("ngan", MemberAccountStatusEngine.truncateStatusReason("ngan"));
        assertEquals(64, MemberAccountStatusEngine
                .truncateStatusReason("x".repeat(500)).length());
    }

    private static void assertConflict(Runnable work) {
        BusinessException ex = assertThrows(BusinessException.class, work::run);
        assertEquals("MEMBER_STATUS_CONFLICT", ex.getErrorCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }
}
