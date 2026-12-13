package com.posadvance.platform.authorization.internal.enums;

import lombok.Getter;

@Getter
public enum AuthorizationReasonCode {
    AUTHORIZED("AUTHORIZED"),
    AUTHORIZED_OWNER("AUTHORIZED_OWNER"),
    ACTION_REQUIRED("ACTION_REQUIRED"),
    MEMBERSHIP_NOT_FOUND("MEMBERSHIP_NOT_FOUND"),
    ACCOUNT_NOT_ACTIVE("ACCOUNT_NOT_ACTIVE"),
    MERCHANT_MISMATCH("MERCHANT_MISMATCH"),
    STORE_ACCESS_DENIED("STORE_ACCESS_DENIED"),
    NO_ROLES_ASSIGNED("NO_ROLES_ASSIGNED"),
    PERMISSION_DENIED("PERMISSION_DENIED"),
    UNKNOWN_ERROR("UNKNOWN_ERROR"),
    EVALUATION_ERROR("EVALUATION_ERROR");

    private final String value;

    AuthorizationReasonCode(String value) {
        this.value = value;
    }

    public static boolean contains(String value) {
        if (value == null) return false;
        for (AuthorizationReasonCode code : values()) {
            if (code.value.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }
}
