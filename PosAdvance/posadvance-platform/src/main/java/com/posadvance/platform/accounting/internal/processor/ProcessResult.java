package com.posadvance.platform.accounting.internal.processor;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

public record ProcessResult(
        Status status,
        String eventId,
        List<UUID> journalEntryIds,
        String message
) {
    public enum Status {
        SUCCESS,
        DUPLICATE_SKIPPED,
        QUARANTINED,
        FAILED,
        PERMANENTLY_FAILED,
        SKIPPED
    }

    public static ProcessResult success(String eventId, List<UUID> journalEntryIds, String message) {
        return new ProcessResult(Status.SUCCESS, eventId, journalEntryIds, message);
    }

    public static ProcessResult duplicateSkipped(String eventId, String message) {
        return new ProcessResult(Status.DUPLICATE_SKIPPED, eventId, Collections.emptyList(), message);
    }

    public static ProcessResult quarantined(String eventId, String message) {
        return new ProcessResult(Status.QUARANTINED, eventId, Collections.emptyList(), message);
    }

    public static ProcessResult failed(String eventId, String message) {
        return new ProcessResult(Status.FAILED, eventId, Collections.emptyList(), message);
    }

    public static ProcessResult permanentlyFailed(String eventId, String message) {
        return new ProcessResult(Status.PERMANENTLY_FAILED, eventId, Collections.emptyList(), message);
    }

    public static ProcessResult skipped(String eventId, String message) {
        return new ProcessResult(Status.SKIPPED, eventId, Collections.emptyList(), message);
    }
}

