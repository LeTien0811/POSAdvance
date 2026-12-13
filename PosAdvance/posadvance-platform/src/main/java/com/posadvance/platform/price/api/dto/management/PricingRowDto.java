package com.posadvance.platform.price.api.dto.management;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PricingRowDto(
        String productId,
        String productName,
        String sku,
        String unitCode,
        String categoryId,
        String categoryName,
        String storeId,
        String productStatus,
        BigDecimal merchantBasePrice,
        BigDecimal storeBasePrice,
        BigDecimal effectivePrice,
        String currencyCode,
        String priceSource, // "STORE_OVERRIDE", "MERCHANT_BASE", "SYSTEM_BASE", "NONE"
        boolean hasOverride,
        String priceStatus,
        LocalDateTime priceUpdatedAt
) {}

