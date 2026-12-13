package com.posadvance.platform.price.api.dto.management;

import java.math.BigDecimal;
import java.util.Map;

public record PriceMatrixRowDto(
        String productId,
        String productName,
        String sku,
        String unitCode,
        String categoryId,
        String categoryName,
        String storeId,
        BigDecimal merchantBasePrice,
        Map<String, StorePriceCellDto> storePrices
) {}

