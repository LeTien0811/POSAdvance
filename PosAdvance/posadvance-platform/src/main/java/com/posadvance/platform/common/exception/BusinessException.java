package com.posadvance.platform.common.exception;

import org.springframework.http.HttpStatus;

public class BusinessException extends RuntimeException {
    private final HttpStatus status;
    private final String errorCode;

    public BusinessException(String message) {
        super(message);
        this.status = HttpStatus.CONFLICT;
        this.errorCode = null;
    }

    public BusinessException(String message, HttpStatus status) {
        super(message);
        this.status = status;
        this.errorCode = null;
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
    }

    public BusinessException(String message, Throwable cause) {
        super(message, cause);
        this.status = HttpStatus.BAD_REQUEST;
        this.errorCode = null;
    }

    public HttpStatus getStatus() {
        return status;
    }

    /** Mã lỗi máy đọc; null nghĩa là handler dùng BAD_REQ_001 như cũ. */
    public String getErrorCode() {
        return errorCode;
    }
}
