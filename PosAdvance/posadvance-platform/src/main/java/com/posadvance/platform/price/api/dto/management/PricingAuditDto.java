package com.posadvance.platform.price.api.dto.management;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * Một dòng lịch sử thay đổi giá theo cặp (sản phẩm, đơn vị) từ
 * pricing_change_audit (Đợt 4 Commit 2b): actor + WorkingContext,
 * giá cũ/mới, khoảng lịch, lý do, correlation.
 */
public record PricingAuditDto(
        String auditId,
        String merchantId,
        String storeId,
        String productId,
        String unitCode,
        String priceTier,
        String action,
        String actorMembershipId,
        String contextType,
        String contextId,
        BigDecimal oldPrice,
        BigDecimal newPrice,
        String currencyCode,
        OffsetDateTime startsAt,
        OffsetDateTime endsAt,
        String reason,
        String correlationId,
        OffsetDateTime createdAt) {
}
