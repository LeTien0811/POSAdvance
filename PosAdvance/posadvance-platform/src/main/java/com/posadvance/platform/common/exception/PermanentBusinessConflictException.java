package com.posadvance.platform.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Exception thrown when an operation cannot proceed due to a permanent business domain conflict
 * (e.g. attempting to pay for an order that is already CANCELLED or EXPIRED).
 * Unlike transient system errors, retrying this operation without manual reconciliation
 * will never succeed.
 */
public class PermanentBusinessConflictException extends BusinessException {

    private final String conflictType;
    private final String resourceId;
    private final String currentStatus;

    public PermanentBusinessConflictException(String message, String conflictType, String resourceId, String currentStatus) {
        super(message, HttpStatus.CONFLICT);
        this.conflictType = conflictType;
        this.resourceId = resourceId;
        this.currentStatus = currentStatus;
    }

    public String getConflictType() {
        return conflictType;
    }

    public String getResourceId() {
        return resourceId;
    }

    public String getCurrentStatus() {
        return currentStatus;
    }
}

