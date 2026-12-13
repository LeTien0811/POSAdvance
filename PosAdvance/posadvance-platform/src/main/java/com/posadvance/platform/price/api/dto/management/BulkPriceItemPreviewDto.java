package com.posadvance.platform.price.api.dto.management;

import java.math.BigDecimal;

public record BulkPriceItemPreviewDto(
        String productId,
        String productName,
        String sku,
        BigDecimal currentPrice,
        BigDecimal newPrice,
        BigDecimal diffAmount,
        BigDecimal diffPercent,
        boolean valid,
        String validationError
) {}

