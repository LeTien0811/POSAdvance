package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.TaxCalculationFacade;
import com.posadvance.platform.accounting.api.tax.TaxQuoteRequest;
import com.posadvance.platform.accounting.api.tax.TaxQuoteResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Public facade implementation of Accounting Tax Core for order checkout tax calculation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TaxCalculationFacadeImpl implements TaxCalculationFacade {

    private final TaxCalculationService taxCalculationService;

    @Override
    public void requireEffectiveMethod(String merchant, java.time.Instant at,
            com.posadvance.platform.accounting.api.tax.TaxCalculationMethod method) {
        taxCalculationService.requireEffectiveMethod(merchant,at,method);
    }

    @Override
    public TaxQuoteResult calculateTaxQuote(TaxQuoteRequest request) {
        log.debug("TaxCalculationFacade: calculating tax quote for merchant={}, items={}",
                request != null ? request.getMerchantId() : "null",
                request != null && request.getLines() != null ? request.getLines().size() : 0);
        return taxCalculationService.calculateTaxQuote(request);
    }
}

