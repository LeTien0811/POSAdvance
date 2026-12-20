package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

/**
 * TAX-UNLOCK-1: cấu hình thuế đang áp dụng (hoặc vừa lưu) của Chuỗi.
 * Không có approvalStatus — đây là cấu hình khách hàng đã khai, hệ thống
 * không phê duyệt pháp lý. {@code configured=false} nghĩa là tại thời điểm
 * hỏi chưa có cấu hình hiệu lực; các trường cấu hình khi đó null và
 * {@code posSellingBlockedReason} là {@code PROFILE_MISSING} (chưa cấu hình)
 * hoặc {@code TAX_CONFIGURATION_NOT_YET_EFFECTIVE} (đã hẹn lịch tương lai).
 * {@code taxCode} có thể null (mã số thuế không bắt buộc khi lưu cấu hình).
 * {@code posSellingEnabled} chỉ true khi khấu trừ đang hiệu lực tại thời
 * điểm tham chiếu của response; trực tiếp luôn false với
 * {@code DIRECT_METHOD_NOT_YET_ENABLED} ở đợt này.
 */
public record TaxConfigurationResponse(
        boolean configured,
        String versionId,
        String merchantId,
        TaxCalculationMethod calculationMethod,
        TaxFilingPeriod filingPeriod,
        String taxpayerId,
        String taxCode,
        String legalName,
        TaxpayerType taxpayerType,
        DirectTaxBasis directTaxBasis,
        Boolean vatRegistered,
        RoundingPolicy roundingPolicy,
        VatPricePolicy defaultVatPricePolicy,
        Instant effectiveFrom,
        Instant effectiveTo,
        Instant recordedAt,
        String changedBy,
        String changeReason,
        boolean posSellingEnabled,
        String posSellingBlockedReason) {

    public static TaxConfigurationResponse notConfigured(String merchantId, String blockedReason) {
        return new TaxConfigurationResponse(false, null, merchantId, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, false, blockedReason);
    }
}
