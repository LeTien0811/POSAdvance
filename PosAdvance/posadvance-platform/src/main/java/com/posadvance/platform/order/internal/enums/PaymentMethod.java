package com.posadvance.platform.order.internal.enums;

public enum PaymentMethod {
    CASH("CASH"),
    MANUAL_TRANSFER("MANUAL_TRANSFER"),
    TRANSFER("TRANSFER"),
    BANK_TRANSFER("BANK_TRANSFER"),
    CARD("CARD");

    private final String value;

    PaymentMethod(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
