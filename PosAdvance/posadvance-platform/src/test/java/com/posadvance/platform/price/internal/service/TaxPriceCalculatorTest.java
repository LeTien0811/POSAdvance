package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.product.api.enums.VatClassification;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class TaxPriceCalculatorTest {
    @Test void grossInclusive10PercentResidualInTax() {
        var b = TaxPriceCalculator.fromGross(new BigDecimal("110000"), VatClassification.RATE_10);
        assertEquals(new BigDecimal("100000"), b.net());
        assertEquals(new BigDecimal("10000"), b.tax());
        assertEquals(b.gross(), b.net().add(b.tax()));
    }
    @Test void grossRoundingKeepsIdentity() {
        var b = TaxPriceCalculator.fromGross(new BigDecimal("100000"), VatClassification.RATE_8);
        assertEquals(b.gross(), b.net().add(b.tax()));
    }
    @Test void kctAndKkkntDistinctFromZeroRate() {
        assertEquals(BigDecimal.ZERO, TaxPriceCalculator.fromGross(
                new BigDecimal("50000"), VatClassification.KCT).tax());
        assertTrue(VatClassification.RATE_0.isTaxableRate());
        assertFalse(VatClassification.KKKNT.isTaxableRate());
    }
    @Test void exclusiveAddsTax() {
        var b = TaxPriceCalculator.fromNet(new BigDecimal("100000"), VatClassification.RATE_5);
        assertEquals(new BigDecimal("105000"), b.gross());
    }
    @Test void buyXGetY() {
        // Mua 2 tặng 1, giỏ 3: trả 2/3 giá đơn vị.
        assertEquals(new BigDecimal("66666.67"), PromotionMath.apply(
                new BigDecimal("100000"), new BigDecimal("3"),
                com.posadvance.platform.catalog.api.enums.PromotionPricingMethod.BUY_X_GET_Y,
                BigDecimal.ONE, new BigDecimal("2")));
    }
}
