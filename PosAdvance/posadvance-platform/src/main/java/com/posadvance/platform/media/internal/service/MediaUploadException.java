package com.posadvance.platform.media.internal.service;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;

/**
 * Lỗi upload media có mã máy đọc; ca 409 đang xử lý và 429 rate
 * limit/quota kèm Retry-After (giây) + retryAt ISO-8601 UTC trong
 * details, MediaExceptionHandler đặt header tương ứng.
 */
public class MediaUploadException extends BusinessException {

    private final Long retryAfterSeconds;

    public MediaUploadException(String message, HttpStatus status, String errorCode) {
        super(message, status, errorCode);
        this.retryAfterSeconds = null;
    }

    public MediaUploadException(String message, HttpStatus status, String errorCode,
            Instant retryAt) {
        super(message, status, errorCode,
                Map.of("retryAt", retryAt.toString()));
        long seconds = Math.max(1,
                java.time.Duration.between(Instant.now(), retryAt).getSeconds());
        this.retryAfterSeconds = seconds;
    }

    public Long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
