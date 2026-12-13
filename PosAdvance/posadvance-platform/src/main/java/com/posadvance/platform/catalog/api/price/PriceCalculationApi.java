package com.posadvance.platform.catalog.api.price;

import com.posadvance.platform.catalog.api.dto.EffectiveProductPriceDto;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteResponse;
import com.posadvance.platform.catalog.api.dto.PriceQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Map;

/**
 * Pricing-owned quote/effective-price contract. Implementations must verify
 * actor, Merchant/Store branch and Product ownership before resolving price;
 * request identifiers alone are not authorization. Missing price is an
 * explicit error/unconfigured state, never price zero.
 */
public interface PriceCalculationApi {

    PriceQuoteResponse calculatePrice(PriceQuoteRequest request);

    PriceBatchQuoteResponse calculateBatch(PriceBatchQuoteRequest request);

    Map<String, EffectiveProductPriceDto> getEffectiveBatchPrices(
            String merchantId,
            String storeId,
            Collection<String> merchantProductIds,
            LocalDateTime atTime);

    Map<String, EffectiveProductPriceDto> getMerchantBatchPrices(
            String merchantId,
            Collection<String> merchantProductIds,
            LocalDateTime atTime);

    Map<String, Map<String, EffectiveProductPriceDto>> getMatrixBatchPrices(
            String merchantId,
            Collection<String> storeIds,
            Collection<String> merchantProductIds,
            LocalDateTime atTime);
}
