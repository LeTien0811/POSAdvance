package com.posadvance.platform.accounting.internal.exception;

public class AccountingPeriodClosedException extends RuntimeException {
    public AccountingPeriodClosedException(String periodCode, String lockStatus) {
        super(String.format("ACCOUNTING_PERIOD_CLOSED: Cannot post to closed or locked period %s (status: %s)", periodCode, lockStatus));
    }

    public AccountingPeriodClosedException(String message) {
        super(message);
    }
}
