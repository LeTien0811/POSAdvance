package com.posadvance.platform.accounting.api.tax;

import lombok.Getter;

/**
 * Thrown when tax rule resolution or tax calculation fails (fail-closed policy).
 */
@Getter
public class TaxResolutionException extends RuntimeException {

    private final String errorCode;
    private final String merchantId;

    public TaxResolutionException(String errorCode, String merchantId, String message) {
        super(message);
        this.errorCode = errorCode;
        this.merchantId = merchantId;
    }

    public TaxResolutionException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
        this.merchantId = null;
    }

    public TaxResolutionException(String errorCode, String merchantId, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.merchantId = merchantId;
    }
}
