package com.posadvance.platform.store.api.dto;

import lombok.Getter;

@Getter
public enum StoreStatus {
    ACTIVE("ACTIVE"),
    INACTIVE("INACTIVE"),
    CLOSED("CLOSED");

    private final String value;

    StoreStatus(String value) {
        this.value = value;
    }

    public static boolean contains(String value) {
        if (value == null) return false;
        for (StoreStatus status : values()) {
            if (status.value.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }
}
