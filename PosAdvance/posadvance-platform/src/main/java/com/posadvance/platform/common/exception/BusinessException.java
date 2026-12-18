package com.posadvance.platform.common.exception;

import java.util.Map;

import org.springframework.http.HttpStatus;

public class BusinessException extends RuntimeException {
    private final HttpStatus status;
    private final String errorCode;
    private final Map<String, Object> details;

    public BusinessException(String message) {
        super(message);
        this.status = HttpStatus.CONFLICT;
        this.errorCode = null;
        this.details = null;
    }

    public BusinessException(String message, HttpStatus status) {
        super(message);
        this.status = status;
        this.errorCode = null;
        this.details = null;
    }

    /**
     * Lỗi nghiệp vụ có mã máy đọc riêng (WC-03): GlobalExceptionHandler đặt
     * mã này vào field status của ErrorResponse để FE bắt đúng, thay vì
     * BAD_REQ_001 chung. Không truyền mã thì giữ nguyên hành vi cũ.
     */
    public BusinessException(String message, HttpStatus status, String errorCode) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.details = null;
    }

    /**
     * Như trên, kèm details máy đọc cho FE (vd suspendedUntil của
     * ACCOUNT_SUSPENDED). GlobalExceptionHandler đặt vào ErrorResponse.details.
     */
    public BusinessException(String message, HttpStatus status, String errorCode,
            Map<String, Object> details) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.details = details;
    }

    public BusinessException(String message, Throwable cause) {
        super(message, cause);
        this.status = HttpStatus.BAD_REQUEST;
        this.errorCode = null;
        this.details = null;
    }

    public HttpStatus getStatus() {
        return status;
    }

    /** Mã lỗi máy đọc; null nghĩa là handler dùng BAD_REQ_001 như cũ. */
    public String getErrorCode() {
        return errorCode;
    }

    /** Details máy đọc kèm theo; null nếu lỗi không có details. */
    public Map<String, Object> getDetails() {
        return details;
    }
}
