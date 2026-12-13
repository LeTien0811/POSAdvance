package com.posadvance.platform.accounting.internal.tax.strategy;

import com.posadvance.platform.accounting.api.tax.TaxCalculationMethod;
import com.posadvance.platform.accounting.api.tax.TaxQuoteRequest;
import com.posadvance.platform.accounting.api.tax.TaxQuoteResult;
import com.posadvance.platform.accounting.api.tax.TaxResolutionException;
import com.posadvance.platform.accounting.api.tax.TaxResolver;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Legacy VAT-quote boundary for DIRECT_METHOD; turnover and value-added bases are distinct.
 * This credit-shaped quote contract remains fail-closed. Household seller liabilities use HouseholdTurnoverTaxApi.
 * Strictly prohibits using credit-method output tax formulas as an unauthorized substitute.
 */
@Slf4j
@Component
public class DirectMethodTaxStrategy implements TaxCalculationStrategy {

    @Override
    public TaxCalculationMethod getMethod() {
        return TaxCalculationMethod.DIRECT_METHOD;
    }

    @Override
    public TaxQuoteResult calculate(TaxQuoteRequest request, TaxpayerProfile profile, TaxResolver resolver) {
        log.error("Fail-closed: DIRECT_METHOD cannot use the credit VAT quote contract for merchant={}", request.getMerchantId());
        throw new TaxResolutionException("TAX_METHOD_UNSUPPORTED", request.getMerchantId(),
                "Phương pháp tính trực tiếp không được biểu diễn bằng VAT quote khấu trừ. Dùng contract HouseholdTurnoverTaxApi riêng với rule đã phê duyệt. " +
                "Tuyệt đối không sử dụng công thức khấu trừ VAT để thay thế trái pháp luật.");
    }
}

