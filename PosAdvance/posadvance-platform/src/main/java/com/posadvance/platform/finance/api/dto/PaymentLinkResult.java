package com.posadvance.platform.finance.api.dto;

/**
 * Public result of payment initialization.
 */
public record PaymentLinkResult(
        boolean success,
        String paymentId,
        String checkoutUrl,
        String qrCode,
        String message
) {
    public static PaymentLinkResult qr(String paymentId, String checkoutUrl, String qrCode) {
        return new PaymentLinkResult(true, paymentId, checkoutUrl, qrCode, "SUCCESS");
    }

    public static PaymentLinkResult failed(String message) {
        return new PaymentLinkResult(false, null, null, null, message);
    }
}
