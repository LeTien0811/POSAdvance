package com.posadvance.platform.accounting.internal.exception;

public class AccountNotPostableException extends RuntimeException {
    public AccountNotPostableException(String accountCode, String reason) {
        super(String.format("ACCOUNT_NOT_POSTABLE: Account %s cannot be used for posting (%s)", accountCode, reason));
    }
}
