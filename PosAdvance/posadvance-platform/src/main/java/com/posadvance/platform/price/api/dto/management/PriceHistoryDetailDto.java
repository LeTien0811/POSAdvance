package com.posadvance.platform.price.api.dto.management;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;

public record PriceHistoryDetailDto(
        String id,
        PriceScope priceScope,
        String productId,
        String productName,
        String sku,
        String storeId,
        String storeName,
        PriceChangeType changeType,
        BigDecimal oldPrice,
        BigDecimal newPrice,
        BigDecimal diffAmount,
        String reason,
        String changedByMembershipId,
        String changedByName,
        LocalDateTime effectiveAt,
        LocalDateTime createdAt
) {}

