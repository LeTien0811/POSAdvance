package com.posadvance.platform.accounting.api;

public record InboxMetricsDto(
        String merchantId,
        long totalReceived,
        long totalProcessed,
        long totalProcessing,
        long totalFailed,
        long totalPermanentlyFailed,
        long totalQuarantined
) {
}

