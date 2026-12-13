package com.posadvance.platform.accounting.internal.tax.strategy;

import com.posadvance.platform.accounting.api.tax.TaxCalculationMethod;
import com.posadvance.platform.accounting.api.tax.TaxQuoteRequest;
import com.posadvance.platform.accounting.api.tax.TaxQuoteResult;
import com.posadvance.platform.accounting.api.tax.TaxResolver;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfile;

/**
 * Strategy interface for VAT calculation under Vietnamese tax regimes.
 */
public interface TaxCalculationStrategy {

    TaxCalculationMethod getMethod();

    TaxQuoteResult calculate(TaxQuoteRequest request, TaxpayerProfile profile, TaxResolver resolver);
}

