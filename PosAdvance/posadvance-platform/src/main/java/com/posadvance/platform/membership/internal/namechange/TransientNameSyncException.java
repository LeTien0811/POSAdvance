package com.posadvance.platform.membership.internal.namechange;

/**
 * Lỗi tạm thời khi đồng bộ tên: giữ PENDING, retry theo backoff.
 * authFailure=true khi Keycloak trả 401/403 (credential admin trục trặc):
 * poller phải abort phần còn lại của batch để tránh FAILED hàng loạt.
 */
public class TransientNameSyncException extends RuntimeException {

    private final String errorCode;
    private final boolean authFailure;
    private final Long retryAfterSeconds;

    public TransientNameSyncException(String errorCode, boolean authFailure, Long retryAfterSeconds, Throwable cause) {
        super(errorCode, cause);
        this.errorCode = errorCode;
        this.authFailure = authFailure;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public String errorCode() {
        return errorCode;
    }

    public boolean authFailure() {
        return authFailure;
    }

    public Long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
