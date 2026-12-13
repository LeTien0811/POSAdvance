package com.posadvance.platform.product.api.enums;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * Phân loại thuế GTGT do người dùng chọn theo hiệu lực đã xác minh (DEC-07).
 * KCT (không chịu thuế) và KKKNT (không kê khai, không nộp) khác thuế suất 0%.
 * Không tự suy thuế suất theo ngành hàng; hiệu lực pháp lý phải kiểm chứng riêng.
 */
public enum VatClassification {
    RATE_0("0"), RATE_5("5"), RATE_8("8"), RATE_10("10"), KCT(null), KKKNT(null);

    private final String percent;

    VatClassification(String percent) { this.percent = percent; }

    /** Thuế suất dạng thập phân; KCT/KKKNT không có thuế suất. */
    public Optional<BigDecimal> rate() {
        return percent == null ? Optional.empty()
                : Optional.of(new BigDecimal(percent).movePointLeft(2));
    }

    public boolean isTaxableRate() { return percent != null; }
}
