package com.posadvance.platform.accounting.internal.domain;

import com.posadvance.platform.accounting.internal.enums.PeriodLockStatus;
import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** DEC-12 guard tests (source only, NOT_RUN). */
class JournalPostingGuardTest {
    @Test void balancedOneSidedPasses() {
        assertDoesNotThrow(() -> JournalPostingGuard.validateBalanced(List.of(
            new JournalPostingGuard.Line(new BigDecimal("100"), null),
            new JournalPostingGuard.Line(null, new BigDecimal("100")))));
    }
    @Test void twoSidedOrUnbalancedRejected() {
        assertThrows(BusinessException.class, () -> JournalPostingGuard.validateBalanced(List.of(
            new JournalPostingGuard.Line(new BigDecimal("100"), new BigDecimal("100")),
            new JournalPostingGuard.Line(null, new BigDecimal("100")))));
        assertThrows(BusinessException.class, () -> JournalPostingGuard.validateBalanced(List.of(
            new JournalPostingGuard.Line(new BigDecimal("90"), null),
            new JournalPostingGuard.Line(null, new BigDecimal("100")))));
    }
    @Test void recognitionNotInferredFromCashOrInvoice() {
        assertThrows(BusinessException.class, () -> JournalPostingGuard.requireRecognitionDate(
            new JournalPostingGuard.Recognition(null, LocalDate.now(), LocalDate.now(), "ORDER", "O1")));
    }
    @Test void hardLockIrreversibleAndRegimeGateFailClosed() {
        assertThrows(BusinessException.class, () -> JournalPostingGuard.validatePeriodTransition(
            PeriodLockStatus.HARD_LOCKED, PeriodLockStatus.OPEN, "reopen"));
        assertThrows(BusinessException.class, () -> JournalPostingGuard.requireVerifiedRegime(false, null));
        assertDoesNotThrow(() -> JournalPostingGuard.requireVerifiedRegime(true, "legal-source-ref"));
    }
}
