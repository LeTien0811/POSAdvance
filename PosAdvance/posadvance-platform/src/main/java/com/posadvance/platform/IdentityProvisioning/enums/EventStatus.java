package com.posadvance.platform.IdentityProvisioning.enums;

public enum EventStatus {
    RECEIVED("RECEIVED"),
    PROCESSING("PROCESSING"),
    PROCESSED("PROCESSED"),
    FAILED("FAILED"),
    BLOCKED_CONFIGURATION("BLOCKED_CONFIGURATION"),
    PERMANENTLY_FAILED("PERMANENTLY_FAILED");

    private final String status;

    EventStatus(String status) {
        this.status = status;
    }

    public String getStatus() {
        return status;
    }
}
