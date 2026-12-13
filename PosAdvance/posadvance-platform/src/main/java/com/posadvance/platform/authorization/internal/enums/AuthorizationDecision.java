package com.posadvance.platform.authorization.internal.enums;

import lombok.Getter;

@Getter
public enum AuthorizationDecision {
    ALLOW("ALLOW"),
    DENY("DENY");

    private final String value;

    AuthorizationDecision(String value) {
        this.value = value;
    }

    public static boolean contains(String value) {
        if (value == null) return false;
        for (AuthorizationDecision decision : values()) {
            if (decision.value.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }
}
