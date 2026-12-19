package com.posadvance.platform.media.internal.web;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import com.posadvance.platform.common.dto.ErrorResponse;
import com.posadvance.platform.media.internal.service.MediaUploadException;

import lombok.extern.slf4j.Slf4j;

/**
 * Map lỗi media/multipart về JSON rõ mã: quá dung lượng 413 (kèm
 * server.tomcat.max-swallow-size để file 3-5MB nhận JSON sạch thay
 * vì cắt kết nối), 409/429 kèm Retry-After. Ưu tiên cao hơn
 * GlobalExceptionHandler (LOWEST_PRECEDENCE) nhưng chỉ bắt lỗi media.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
@Slf4j
public class MediaExceptionHandler {

    @ExceptionHandler(MediaUploadException.class)
    public ResponseEntity<ErrorResponse> handleMediaUpload(MediaUploadException ex) {
        log.warn("media upload rejected code={} status={}",
                ex.getErrorCode(), ex.getStatus().value());
        ErrorResponse error = new ErrorResponse(
                ex.getErrorCode() != null ? ex.getErrorCode() : "MEDIA_ERROR",
                ex.getMessage(), System.currentTimeMillis());
        error.setDetails(ex.getDetails());
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(ex.getStatus());
        if (ex.retryAfterSeconds() != null) {
            builder.header(HttpHeaders.RETRY_AFTER,
                    Long.toString(ex.retryAfterSeconds()));
        }
        return builder.body(error);
    }

    @ExceptionHandler({ MaxUploadSizeExceededException.class, MultipartException.class })
    public ResponseEntity<ErrorResponse> handleMultipart(Exception ex) {
        log.warn("multipart rejected [{}]", ex.getClass().getSimpleName());
        ErrorResponse error = new ErrorResponse("MEDIA_FILE_TOO_LARGE",
                "File ảnh vượt quá dung lượng cho phép", System.currentTimeMillis());
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(error);
    }
}
