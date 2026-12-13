package com.posadvance.platform.membership.internal.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum WorkingStatus {
    PENDING("PENDING"),
    WORKING("WORKING"),
    ACTIVE("ACTIVE"), // Hoat dong
    ON_LEAVE("ON_LEAVE"), // tam nghi dai hang
    SUSPENDED("SUSPENDED"), // tam dinh chi khoa tai khoan
    TERMINATED("TERMINATED"), // bu cham duc hop dong
    INACTIVE("INACTIVE"); // ngung hoat dong tam thoi

    private final String value;
}
