package com.posadvance.platform.accounting.internal.enums;

public enum JournalEntryStatus {
    DRAFT("DRAFT"),
    VALIDATED("VALIDATED"),
    POSTED("POSTED"),
    REVERSED("REVERSED");

    private final String value;

    JournalEntryStatus(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
