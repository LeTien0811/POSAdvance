package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.TaxQuoteRequest;
import com.posadvance.platform.accounting.api.tax.TaxQuoteResult;

/**
 * Internal service for tax quote calculation in Accounting module.
 */
public interface TaxCalculationService {

    TaxQuoteResult calculateTaxQuote(TaxQuoteRequest request);

    default void requireEffectiveMethod(String merchant, java.time.Instant at, com.posadvance.platform.accounting.api.tax.TaxCalculationMethod method) { }
}

