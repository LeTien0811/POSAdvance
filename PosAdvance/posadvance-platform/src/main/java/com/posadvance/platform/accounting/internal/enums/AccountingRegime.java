package com.posadvance.platform.accounting.internal.enums;

public enum AccountingRegime {
    CIRCULAR_99("CIRCULAR_99"),
    CIRCULAR_133("CIRCULAR_133");

    private final String value;

    AccountingRegime(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
