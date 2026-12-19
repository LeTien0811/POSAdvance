package com.posadvance.platform.media.internal.port;

import org.springframework.http.HttpStatus;

/**
 * Lỗi provider đã phân loại (mục 5.4 kế hoạch): failureCode lưu vào
 * media_asset.failure_code, httpStatus map ra response. Không chứa
 * credential/chữ ký/body thô của provider.
 */
public class MediaStorageException extends RuntimeException {

    private final String failureCode;
    private final HttpStatus httpStatus;

    public MediaStorageException(String failureCode, HttpStatus httpStatus, String message) {
        super(message);
        this.failureCode = failureCode;
        this.httpStatus = httpStatus;
    }

    public MediaStorageException(String failureCode, HttpStatus httpStatus,
            String message, Throwable cause) {
        super(message, cause);
        this.failureCode = failureCode;
        this.httpStatus = httpStatus;
    }

    public String failureCode() {
        return failureCode;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
