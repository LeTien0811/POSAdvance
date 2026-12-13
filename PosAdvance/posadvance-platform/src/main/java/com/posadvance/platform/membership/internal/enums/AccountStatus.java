package com.posadvance.platform.membership.internal.enums;

import lombok.Getter;

@Getter
public enum AccountStatus {
    ACTIVE("ACTIVE"),
    INACTIVE("INACTIVE"),
    SUSPENDED("SUSPENDED");

    private final String value;

    AccountStatus(String value) {
        this.value = value;
    }
}
