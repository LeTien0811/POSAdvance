package com.posadvance.platform.price.api.dto.management;

import java.math.BigDecimal;

public record StorePriceCellDto(
        String storeId,
        String storeName,
        BigDecimal price,
        boolean isOverride,
        String priceSource, // "STORE_OVERRIDE", "MERCHANT_BASE", "NOT_CONFIGURED", "NOT_APPLICABLE"
        String status
) {}

