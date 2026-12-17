package com.posadvance.platform.order.internal.enums;

public enum PaymentMethod {
    CASH("CASH"),
    MANUAL_TRANSFER("MANUAL_TRANSFER"),
    TRANSFER("TRANSFER"),
    BANK_TRANSFER("BANK_TRANSFER"),
    CARD("CARD"),
    /** Ghi sổ nợ khách (FIN-07): hàng đã giao, tiền thu sau qua trả nợ. */
    DEBT("DEBT");

    private final String value;

    PaymentMethod(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }
}
