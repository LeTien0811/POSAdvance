package com.posadvance.platform.accounting.internal.enums;

public enum AccountNature {
    DEBIT("DEBIT"),
    CREDIT("CREDIT"),
    DUAL("DUAL");

    private final String value;

    AccountNature(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
