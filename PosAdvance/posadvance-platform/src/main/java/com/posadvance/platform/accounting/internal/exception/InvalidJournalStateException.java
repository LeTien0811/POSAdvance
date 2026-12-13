package com.posadvance.platform.accounting.internal.exception;

public class InvalidJournalStateException extends RuntimeException {
    public InvalidJournalStateException(String message) {
        super(message);
    }
}
