package com.posadvance.platform.accounting.internal.exception;

import java.math.BigDecimal;

public class UnbalancedJournalException extends RuntimeException {
    public UnbalancedJournalException(BigDecimal totalDebit, BigDecimal totalCredit) {
        super(String.format("UNBALANCED_JOURNAL: Total debit (%s) must equal total credit (%s)", totalDebit, totalCredit));
    }

    public UnbalancedJournalException(String message) {
        super(message);
    }
}
