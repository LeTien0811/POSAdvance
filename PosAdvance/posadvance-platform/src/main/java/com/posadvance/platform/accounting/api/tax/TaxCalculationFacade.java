package com.posadvance.platform.accounting.api.tax;

/**
 * Public facade of the Accounting Tax Core module for tax quote evaluation.
 */
public interface TaxCalculationFacade {

    /**
     * Computes tax quote breakdown for an order checkout request.
     *
     * @param request TaxQuoteRequest containing merchant, store, items, and tax parameters
     * @return TaxQuoteResult containing line results, tax breakdowns, and document totals
     * @throws TaxResolutionException if merchant profile is missing, rule not found, or calculation fails
     */
    TaxQuoteResult calculateTaxQuote(TaxQuoteRequest request);

    default void requireEffectiveMethod(String merchant, java.time.Instant at, TaxCalculationMethod method) { }
}

