package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

/**
 * Resolver contract for determining the applicable TaxRule for a given product and merchant
 * at an effective timestamp under a specified tax policy version.
 */
public interface TaxResolver {

    /**
     * Resolves the tax rule for a product.
     *
     * @param merchantId        Merchant tenant ID
     * @param merchantProductId Product ID
     * @param timestamp         Time of transaction
     * @param policyVersion     Tax policy version (e.g. "VN-VAT-2026.1")
     * @return Resolved TaxRuleDto
     * @throws TaxResolutionException if no rule exists or rule is not approved
     */
    TaxRuleDto resolveRule(String merchantId, String merchantProductId, Instant timestamp, String policyVersion);
}

