package com.posadvance.platform.accounting.internal.enums;

public enum PeriodLockStatus {
    OPEN("OPEN"),
    SOFT_LOCKED("SOFT_LOCKED"),
    HARD_LOCKED("HARD_LOCKED");

    private final String value;

    PeriodLockStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
