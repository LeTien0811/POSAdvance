package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionItem;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/**
 * Đợt 5 Commit 1: entity Promotion/PromotionItem tương thích schema
 * V5_147 (Instant/TIMESTAMPTZ, unit_code, concentratedProgram).
 * NOT_RUN phía Muse; Owner chạy cùng suite backend.
 */
class PromotionDot5Commit1EntityTest {

    @Test
    void wallClockConvertsThroughAsiaHoChiMinhWithoutSevenHourDrift() {
        LocalDateTime wall = LocalDateTime.of(2026, 12, 20, 8, 30);
        Instant instant = Promotion.toInstant(wall);
        // 08:30 giờ Việt Nam = 01:30 UTC.
        assertEquals(Instant.parse("2026-12-20T01:30:00Z"), instant);
        assertEquals(wall, Promotion.toLocal(instant));
        assertNull(Promotion.toInstant(null));
        assertNull(Promotion.toLocal(null));
    }

    @Test
    void promotionDefaultsAreNotConcentratedAndExposeLocalBounds() {
        Promotion promotion = Promotion.builder()
                .startsAt(Instant.parse("2026-12-20T01:30:00Z"))
                .endsAt(Instant.parse("2026-12-27T01:30:00Z"))
                .build();
        assertFalse(promotion.isConcentratedProgram());
        assertNull(promotion.getLegalReference());
        assertEquals(LocalDateTime.of(2026, 12, 20, 8, 30), promotion.startsAtLocal());
        assertEquals(LocalDateTime.of(2026, 12, 27, 8, 30), promotion.endsAtLocal());
    }

    @Test
    void promotionItemCarriesUnitCode() {
        PromotionItem item = PromotionItem.builder()
                .promotionId("promo-1")
                .merchantProductId("product-1")
                .unitCode("LON")
                .value(new BigDecimal("10"))
                .build();
        assertEquals("LON", item.getUnitCode());
        assertEquals("product-1", item.getMerchantProductId());
    }
}
