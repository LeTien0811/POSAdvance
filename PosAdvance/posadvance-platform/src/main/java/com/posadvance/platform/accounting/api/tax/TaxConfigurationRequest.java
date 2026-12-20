package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

/**
 * TAX-UNLOCK-1: cấu hình thuế trực tiếp cấp Chuỗi Kinh Doanh, không phê duyệt.
 *
 * <p>Chỉ {@code calculationMethod} và {@code filingPeriod} bắt buộc; các trường
 * còn lại bỏ trống sẽ kế thừa phiên bản gần nhất, lần đầu lấy từ dữ liệu Chuỗi
 * và mặc định vận hành (xem TaxConfigurationService). API cấu hình này không
 * nhận {@code taxpayerId}/{@code taxCode} từ client (gửi kèm là field lạ, bị
 * từ chối 400): phiên bản mới luôn có {@code taxpayerId} nội bộ bằng merchantId
 * và {@code taxCode} null — không kế thừa ngầm từ phiên bản cũ, không lấy từ
 * tóm tắt Chuỗi (Response vẫn trả hai trường này từ DB). {@code legalName}
 * bỏ trống lần đầu mặc định là displayName của Chuỗi, sửa tay được. {@code effectiveFrom}
 * null = thời điểm máy chủ dưới khóa Chuỗi; chỉ nhận hiện tại/tương lai.
 * Không có {@code effectiveTo}: khoảng mới luôn {@code [effectiveFrom, null)},
 * phiên bản sau cắt timeline. Field lạ trong JSON (kể cả {@code effectiveTo})
 * bị từ chối 400, không âm thầm nuốt ý định của client. Client không truyền
 * merchantId — Chuỗi lấy từ WorkingContext đã xác thực.
 */
public record TaxConfigurationRequest(
        TaxCalculationMethod calculationMethod,
        TaxFilingPeriod filingPeriod,
        String legalName,
        TaxpayerType taxpayerType,
        DirectTaxBasis directTaxBasis,
        Boolean vatRegistered,
        RoundingPolicy roundingPolicy,
        VatPricePolicy defaultVatPricePolicy,
        Instant effectiveFrom,
        String changeReason) { }
