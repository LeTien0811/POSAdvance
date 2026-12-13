package com.posadvance.platform.accounting.internal.enums;

public enum JournalEntryType {
    STANDARD("STANDARD"),
    REVERSAL("REVERSAL"),
    ADJUSTMENT("ADJUSTMENT"),
    CLOSING("CLOSING");

    private final String value;

    JournalEntryType(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
