package com.posadvance.platform.catalog.api.dto;

import com.posadvance.platform.catalog.api.enums.PriceSource;
import lombok.Builder;

import java.math.BigDecimal;

/**
 * Effective unit-price projection. {@code priceConfigured=false} is the
 * explicit PRICE_NOT_CONFIGURED state: price/source/version fields are null
 * and must never be interpreted as price zero. A configured base price may
 * be zero (free/gift item, Owner decision Dot 4); only negative is invalid.
 */
@Builder
public record EffectiveProductPriceDto(
        String merchantProductId,
        BigDecimal baseSalePrice,
        BigDecimal effectivePrice,
        String currencyCode,
        boolean hasPromotion,
        boolean priceConfigured,
        PriceSource priceSource,
        Long priceVersion,
        String promotionName,
        String sourcePriceId) {

    public EffectiveProductPriceDto {
        if (merchantProductId == null || merchantProductId.isBlank()) {
            throw new IllegalArgumentException("merchantProductId is required");
        }
        if (currencyCode == null || currencyCode.isBlank()) {
            throw new IllegalArgumentException("currencyCode is required");
        }
        if (priceConfigured) {
            if (baseSalePrice == null || baseSalePrice.signum() < 0
                    || effectivePrice == null || effectivePrice.signum() < 0
                    || priceSource == null || priceVersion == null || priceVersion < 0
                    || sourcePriceId == null || sourcePriceId.isBlank()) {
                throw new IllegalArgumentException("configured price evidence is incomplete");
            }
        } else if (baseSalePrice != null || effectivePrice != null || priceSource != null
                || priceVersion != null || sourcePriceId != null || hasPromotion) {
            throw new IllegalArgumentException("unconfigured price must not carry price evidence");
        }
    }
}
