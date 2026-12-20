package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

/**
 * TAX-UNLOCK-1: cấu hình thuế trực tiếp cấp Chuỗi Kinh Doanh, không phê duyệt.
 *
 * <p>Chỉ {@code calculationMethod} và {@code filingPeriod} bắt buộc; các trường
 * còn lại bỏ trống sẽ kế thừa phiên bản gần nhất, lần đầu lấy từ dữ liệu Chuỗi
 * và mặc định vận hành (xem TaxConfigurationService). {@code effectiveFrom}
 * null = thời điểm máy chủ dưới khóa Chuỗi; chỉ nhận hiện tại/tương lai.
 * Không có {@code effectiveTo}: khoảng mới luôn {@code [effectiveFrom, null)},
 * phiên bản sau cắt timeline. Field lạ trong JSON (kể cả {@code effectiveTo})
 * bị từ chối 400, không âm thầm nuốt ý định của client. Client không truyền
 * merchantId — Chuỗi lấy từ WorkingContext đã xác thực.
 */
public record TaxConfigurationRequest(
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
        String changeReason) { }
