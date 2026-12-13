package com.posadvance.platform.accounting.internal.enums;

public enum AccountCategory {
    ASSET("ASSET"),
    LIABILITY("LIABILITY"),
    EQUITY("EQUITY"),
    REVENUE("REVENUE"),
    EXPENSE("EXPENSE"),
    OFF_BALANCE("OFF_BALANCE");

    private final String value;

    AccountCategory(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
