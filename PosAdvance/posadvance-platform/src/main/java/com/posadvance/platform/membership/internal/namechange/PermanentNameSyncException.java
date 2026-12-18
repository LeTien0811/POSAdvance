package com.posadvance.platform.membership.internal.namechange;

/**
 * Lỗi vĩnh viễn khi đồng bộ tên (Keycloak 400/404, subject lệch):
 * chuyển thẳng FAILED, không đốt lượt retry.
 */
public class PermanentNameSyncException extends RuntimeException {

    private final String errorCode;

    public PermanentNameSyncException(String errorCode, Throwable cause) {
        super(errorCode, cause);
        this.errorCode = errorCode;
    }

    public String errorCode() {
        return errorCode;
    }
}
