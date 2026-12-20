package com.posadvance.platform.accounting.internal.tax.strategy;

import com.posadvance.platform.accounting.api.tax.RoundingPolicy;
import com.posadvance.platform.accounting.api.tax.TaxCalculationMethod;
import com.posadvance.platform.accounting.api.tax.TaxCategory;
import com.posadvance.platform.accounting.api.tax.TaxQuoteLineRequest;
import com.posadvance.platform.accounting.api.tax.TaxQuoteRequest;
import com.posadvance.platform.accounting.api.tax.TaxResolutionException;
import com.posadvance.platform.accounting.api.tax.TaxResolver;
import com.posadvance.platform.accounting.api.tax.VatPricePolicy;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfile;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 6A-3: Tax Core tính theo phân loại VAT động của Product, không cần
 * rule in-memory theo product; hồ sơ Chuỗi vẫn quyết định chính sách
 * giá gồm/chưa gồm VAT.
 */
class CreditMethodDynamicVatTest {

    private final CreditMethodTaxStrategy strategy = new CreditMethodTaxStrategy();

    @Test
    void taxableInclusiveSplitsVatFromLineAmount() {
        var resolver = mock(TaxResolver.class);
        var result = strategy.calculate(request(line("VAT_10", "TAXABLE",
                "10", "0.10", "110000")), profile(VatPricePolicy.INCLUSIVE), resolver);

        var line = result.getLines().get(0);
        assertEquals(TaxCategory.TAXABLE_RATE, line.getTaxCategory());
        assertEquals(0, line.getTaxableBase().compareTo(new BigDecimal("100000")));
        assertEquals(0, line.getVatAmount().compareTo(new BigDecimal("10000")));
        assertEquals(0, line.getLinePayable().compareTo(new BigDecimal("110000")));
        verifyNoInteractions(resolver);
    }

    @Test
    void zeroRateExemptAndNotDeclaredMapToExplicitCategories() {
        var zero = strategy.calculate(request(line("VAT_0", "TAXABLE",
                "0", "0", "50000")), profile(VatPricePolicy.INCLUSIVE),
                mock(TaxResolver.class)).getLines().get(0);
        assertEquals(TaxCategory.ZERO_RATE, zero.getTaxCategory());
        assertEquals(0, zero.getVatAmount().compareTo(BigDecimal.ZERO));

        var exempt = strategy.calculate(request(line("KCT", "EXEMPT",
                null, null, "50000")), profile(VatPricePolicy.INCLUSIVE),
                mock(TaxResolver.class)).getLines().get(0);
        assertEquals(TaxCategory.NON_TAXABLE, exempt.getTaxCategory());
        assertEquals(0, exempt.getNonTaxableAmount().compareTo(new BigDecimal("50000")));

        var notDeclared = strategy.calculate(request(line("KKKNT", "NOT_DECLARED",
                null, null, "50000")), profile(VatPricePolicy.INCLUSIVE),
                mock(TaxResolver.class)).getLines().get(0);
        assertEquals(TaxCategory.OUT_OF_SCOPE, notDeclared.getTaxCategory());
        assertEquals(0, notDeclared.getOutsideScopeAmount()
                .compareTo(new BigDecimal("50000")));
    }

    @Test
    void inconsistentClassificationFailsClosed() {
        var ex = assertThrows(TaxResolutionException.class, () ->
                strategy.calculate(request(line("VAT_10", "TAXABLE",
                        "10", "0.08", "110000")), profile(VatPricePolicy.INCLUSIVE),
                        mock(TaxResolver.class)));
        assertEquals("TAX_CLASSIFICATION_INVALID", ex.getErrorCode());

        assertThrows(TaxResolutionException.class, () ->
                strategy.calculate(request(line("KCT", "EXEMPT",
                        "0", "0", "50000")), profile(VatPricePolicy.INCLUSIVE),
                        mock(TaxResolver.class)));
    }

    @Test
    void configuredZeroAmountLineCalculatesZero() {
        var line = strategy.calculate(request(line("VAT_10", "TAXABLE",
                "10", "0.10", "0")), profile(VatPricePolicy.INCLUSIVE),
                mock(TaxResolver.class)).getLines().get(0);
        assertEquals(0, line.getLinePayable().compareTo(BigDecimal.ZERO));
        assertEquals(0, line.getVatAmount().compareTo(BigDecimal.ZERO));
    }

    private static TaxQuoteRequest request(TaxQuoteLineRequest line) {
        return TaxQuoteRequest.builder()
                .merchantId("merchant-1")
                .storeId("store-1")
                .lines(List.of(line))
                .build();
    }

    private static TaxQuoteLineRequest line(String code, String treatment,
            String percent, String fraction, String amount) {
        return TaxQuoteLineRequest.builder()
                .lineId("line-1")
                .merchantProductId("product-1")
                .quantity(BigDecimal.ONE)
                .lineAmount(new BigDecimal(amount))
                .vatClassificationCode(code)
                .vatTaxTreatment(treatment)
                .vatRatePercent(percent == null ? null : new BigDecimal(percent))
                .vatRateFraction(fraction == null ? null : new BigDecimal(fraction))
                .vatEinvoiceTaxCode(code)
                .build();
    }

    private static TaxpayerProfile profile(VatPricePolicy policy) {
        return TaxpayerProfile.builder()
                .merchantId("merchant-1")
                .calculationMethod(TaxCalculationMethod.CREDIT_METHOD)
                .defaultVatPricePolicy(policy)
                .defaultRoundingPolicy(RoundingPolicy.PER_LINE)
                .status("ACTIVE")
                .build();
    }
}
