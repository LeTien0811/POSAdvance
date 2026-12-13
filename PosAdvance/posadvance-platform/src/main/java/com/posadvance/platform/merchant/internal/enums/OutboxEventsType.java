package com.posadvance.platform.merchant.internal.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum OutboxEventsType {
    IDENTITY_ROLE_ASSIGNMENT_REQUESTED("IDENTITY_ROLE_ASSIGNMENT_REQUESTED", "identity.role-assignment.requested.v1");

    private final String eventType;
    private final String topic;
}
