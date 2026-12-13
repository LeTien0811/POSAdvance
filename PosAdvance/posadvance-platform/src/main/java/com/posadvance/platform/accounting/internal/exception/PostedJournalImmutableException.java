package com.posadvance.platform.accounting.internal.exception;

public class PostedJournalImmutableException extends RuntimeException {
    public PostedJournalImmutableException(String entryNumber) {
        super(String.format("POSTED_JOURNAL_IMMUTABLE: Entry %s is in POSTED or REVERSED state and cannot be modified or deleted", entryNumber));
    }

    public PostedJournalImmutableException(String message, Throwable cause) {
        super(message, cause);
    }
}
