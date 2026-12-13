package com.posadvance.platform.accounting.internal.enums;

public enum VatCalculationMethod {
    UNCONFIGURED("UNCONFIGURED"),
    DEDUCTION("DEDUCTION"),
    DIRECT_PERCENTAGE("DIRECT_PERCENTAGE"),
    DIRECT_VALUE_ADDED("DIRECT_VALUE_ADDED");

    private final String value;

    VatCalculationMethod(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
