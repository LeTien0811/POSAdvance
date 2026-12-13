package com.posadvance.platform.membership.internal.service.invitation;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.posadvance.platform.common.exception.BusinessException;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class InvitationWorkingTermTest {
    private static final String ZONE = "Asia/Ho_Chi_Minh";

    @Test
    void acceptsFutureWorkWithConfiguredTimeZone() {
        LocalDate start = LocalDate.now(ZoneId.of(ZONE)).plusDays(2);
        assertDoesNotThrow(() -> InvitationApprovalCommands.checkWorkingTerm(start, start.plusDays(30), ZONE, ZONE));
    }

    @Test
    void acceptsOpenEndedWork() {
        assertDoesNotThrow(() -> InvitationApprovalCommands.checkWorkingTerm(LocalDate.of(2020, 1, 1), null, ZONE, ZONE));
    }

    @Test
    void rejectsMismatchedOrInvalidTimeZone() {
        LocalDate start = LocalDate.of(2026, 1, 1);
        assertThrows(BusinessException.class,
                () -> InvitationApprovalCommands.checkWorkingTerm(start, null, "UTC", ZONE));
        assertThrows(BusinessException.class,
                () -> InvitationApprovalCommands.checkWorkingTerm(start, null, "invalid-zone", "invalid-zone"));
    }

    @Test
    void rejectsEndedOrEmptyTerm() {
        LocalDate today = LocalDate.now(ZoneId.of(ZONE));
        assertThrows(BusinessException.class,
                () -> InvitationApprovalCommands.checkWorkingTerm(today.minusDays(1), today, ZONE, ZONE));
        assertThrows(BusinessException.class,
                () -> InvitationApprovalCommands.checkWorkingTerm(today, today, ZONE, ZONE));
    }
}
