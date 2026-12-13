package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.dto.EffectiveProductPriceDto;
import com.posadvance.platform.product.api.enums.PriceSource;
import com.posadvance.platform.product.api.spi.ProductPricingLookupSpi;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class ProductPricingLookupSpiImpl implements ProductPricingLookupSpi {

    private final PriceCalculationService priceCalculationService;

    @Override
    public Map<String, EffectivePriceSummary> getEffectiveBatchPrices(
            String merchantId, String storeId, Collection<String> productIds) {
        Map<String, EffectiveProductPriceDto> prices = priceCalculationService.getEffectiveBatchPrices(
                merchantId, storeId, productIds, LocalDateTime.now());
        return prices.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> toSummary(e.getValue())
                ));
    }

    @Override
    public Map<String, EffectivePriceSummary> getMerchantBatchPrices(
            String merchantId, Collection<String> productIds) {
        Map<String, EffectiveProductPriceDto> prices = priceCalculationService.getMerchantBatchPrices(
                merchantId, productIds, LocalDateTime.now());
        return prices.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> toSummary(e.getValue())
                ));
    }

    @Override
    public Map<String, Map<String, EffectivePriceSummary>> getMatrixBatchPrices(
            String merchantId, Collection<String> storeIds, Collection<String> productIds) {
        Map<String, Map<String, EffectiveProductPriceDto>> matrix = priceCalculationService.getMatrixBatchPrices(
                merchantId, storeIds, productIds, LocalDateTime.now());
        Map<String, Map<String, EffectivePriceSummary>> result = new HashMap<>();
        for (Map.Entry<String, Map<String, EffectiveProductPriceDto>> storeEntry : matrix.entrySet()) {
            Map<String, EffectivePriceSummary> prodMap = storeEntry.getValue().entrySet().stream()
                    .collect(Collectors.toMap(
                            Map.Entry::getKey,
                            e -> toSummary(e.getValue())
                    ));
            result.put(storeEntry.getKey(), prodMap);
        }
        return result;
    }

    @Override
    public List<String> getConfiguredProductIds(String merchantId, String storeId) {
        return priceCalculationService.getConfiguredProductIds(merchantId, storeId);
    }

    private EffectivePriceSummary toSummary(EffectiveProductPriceDto dto) {
        if (dto == null) {
            return null;
        }
        PriceSource source = dto.priceSource() != null
                ? PriceSource.valueOf(dto.priceSource().name())
                : null;
        return new EffectivePriceSummary(
                dto.merchantProductId(),
                dto.effectivePrice(),
                dto.currencyCode(),
                source,
                dto.hasPromotion(),
                dto.promotionName()
        );
    }
}
