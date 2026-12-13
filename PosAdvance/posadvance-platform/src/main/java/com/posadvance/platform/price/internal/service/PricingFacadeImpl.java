package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.dto.EffectiveProductPriceDto;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceBatchQuoteResponse;
import com.posadvance.platform.catalog.api.dto.PriceQuoteRequest;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;
import com.posadvance.platform.catalog.api.price.PriceCalculationApi;
import com.posadvance.platform.common.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PricingFacadeImpl implements PricingFacade, PriceCalculationApi {

    private final PriceCalculationService priceCalculationService;

    @Override
    public PriceQuoteResponse calculatePrice(PriceQuoteRequest request) {
        return priceCalculationService.calculatePrice(request);
    }

    @Override
    public PriceBatchQuoteResponse calculateBatch(PriceBatchQuoteRequest request) {
        return priceCalculationService.calculateBatch(request);
    }

    @Override
    public PriceQuoteResponse getPriceOnSale(String storeId, String merchantProductId, BigDecimal quantity) {
        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        PriceQuoteRequest request = PriceQuoteRequest.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .merchantProductId(merchantProductId)
                .quantity(quantity != null ? quantity : BigDecimal.ONE)
                .build();
        return priceCalculationService.calculatePrice(request);
    }

    @Override
    public PriceBatchQuoteResponse getPriceProducts(String storeId, List<PriceBatchQuoteRequest.ItemQuote> items) {
        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        PriceBatchQuoteRequest request = PriceBatchQuoteRequest.builder()
                .merchantId(merchantId)
                .storeId(storeId)
                .items(items)
                .build();
        return priceCalculationService.calculateBatch(request);
    }

    @Override
    public BigDecimal getBasePrice(String merchantProductId, String storeId) {
        PriceQuoteResponse quote = getPriceOnSale(storeId, merchantProductId, BigDecimal.ONE);
        return quote.getBaseUnitPrice();
    }

    @Override
    public Map<String, EffectiveProductPriceDto> getEffectiveBatchPrices(
            String merchantId, String storeId, Collection<String> merchantProductIds, LocalDateTime atTime) {
        return priceCalculationService.getEffectiveBatchPrices(merchantId, storeId, merchantProductIds, atTime);
    }

    @Override
    public Map<String, EffectiveProductPriceDto> getMerchantBatchPrices(
            String merchantId, Collection<String> merchantProductIds, LocalDateTime atTime) {
        return priceCalculationService.getMerchantBatchPrices(merchantId, merchantProductIds, atTime);
    }

    @Override
    public Map<String, Map<String, EffectiveProductPriceDto>> getMatrixBatchPrices(
            String merchantId, Collection<String> storeIds, Collection<String> merchantProductIds, LocalDateTime atTime) {
        return priceCalculationService.getMatrixBatchPrices(merchantId, storeIds, merchantProductIds, atTime);
    }
}
