package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.enums.VatClassification;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Tính giá gộp/ròng/thuế bằng BigDecimal (DEC-08).
 * gross = net x (1+r); net = gross/(1+r); tax = gross - net.
 * Làm tròn HALF_UP tới đồng (0 chữ số thập phân); phần dư làm tròn nằm ở
 * tax để gross = net + tax luôn đúng tuyệt đối. KCT/KKKNT: tax = 0,
 * gross = net, nhưng phân loại vẫn được giữ riêng trong snapshot chứng từ.
 */
public final class TaxPriceCalculator {
    private TaxPriceCalculator() {}

    public record Breakdown(BigDecimal gross, BigDecimal net, BigDecimal tax,
                            VatClassification classification, PriceTaxBasis basis) {}

    public static Breakdown fromGross(BigDecimal gross, VatClassification classification) {
        requireNonNegative(gross);
        Objects.requireNonNull(classification, "classification");
        BigDecimal g = gross.setScale(0, RoundingMode.HALF_UP);
        if (!classification.isTaxableRate()) {
            return new Breakdown(g, g, BigDecimal.ZERO, classification, PriceTaxBasis.INCLUSIVE_TAX);
        }
        BigDecimal rate = classification.rate().orElseThrow();
        BigDecimal net = g.divide(BigDecimal.ONE.add(rate), 0, RoundingMode.HALF_UP);
        return new Breakdown(g, net, g.subtract(net), classification, PriceTaxBasis.INCLUSIVE_TAX);
    }

    public static Breakdown fromNet(BigDecimal net, VatClassification classification) {
        requireNonNegative(net);
        Objects.requireNonNull(classification, "classification");
        BigDecimal n = net.setScale(0, RoundingMode.HALF_UP);
        if (!classification.isTaxableRate()) {
            return new Breakdown(n, n, BigDecimal.ZERO, classification, PriceTaxBasis.EXCLUSIVE_TAX);
        }
        BigDecimal rate = classification.rate().orElseThrow();
        BigDecimal tax = n.multiply(rate).setScale(0, RoundingMode.HALF_UP);
        return new Breakdown(n.add(tax), n, tax, classification, PriceTaxBasis.EXCLUSIVE_TAX);
    }

    public static Breakdown breakdown(BigDecimal price, PriceTaxBasis basis,
                                      VatClassification classification) {
        Objects.requireNonNull(basis, "basis");
        return basis == PriceTaxBasis.EXCLUSIVE_TAX
                ? fromNet(price, classification) : fromGross(price, classification);
    }

    // Giá 0 đã cấu hình là giá hợp lệ (ADR-PRICING-004); chỉ chặn
    // null/âm. Chưa cấu hình giá là trạng thái riêng ở PricingQueryApi,
    // không đi qua calculator này với giá bịa 0.
    private static void requireNonNegative(BigDecimal value) {
        if (value == null || value.signum() < 0) {
            throw new IllegalArgumentException("PRICE_INVALID: giá không được âm");
        }
    }
}
