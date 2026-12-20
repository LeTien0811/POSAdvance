package com.posadvance.platform.common.exception;

import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

public class BusinessException extends RuntimeException {
    /**
     * Nhiều helper nội bộ ném lỗi bằng chính mã máy đọc làm message
     * (vd error("INSUFFICIENT_STOCK", CONFLICT)). Nhận diện dạng mã này
     * để errorCode không bị null và FE đọc đúng field status; message
     * câu chữ bình thường vẫn giữ errorCode null như cũ.
     */
    private static final Pattern MACHINE_CODE = Pattern.compile("[A-Z][A-Z0-9_]{2,}");

    private final HttpStatus status;
    private final String errorCode;
    private final Map<String, Object> details;

    public BusinessException(String message) {
        super(message);
        this.status = HttpStatus.CONFLICT;
        this.errorCode = machineCode(message);
        this.details = null;
    }

    public BusinessException(String message, HttpStatus status) {
        super(message);
        this.status = status;
        this.errorCode = machineCode(message);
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
        this.errorCode = machineCode(message);
        this.details = null;
    }

    private static String machineCode(String message) {
        return message != null && MACHINE_CODE.matcher(message).matches() ? message : null;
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
