package com.posadvance.platform.accounting.internal.exception;

public class DuplicateBusinessPostingException extends RuntimeException {
    public DuplicateBusinessPostingException(String businessPostingKey) {
        super(String.format("DUPLICATE_BUSINESS_POSTING: Business posting key '%s' has already been posted to the general ledger", businessPostingKey));
    }
}
