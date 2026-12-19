package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionItem;
import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Static regression tests for PRI/PRO invariants. NOT_RUN in this environment
 * (no Owner execution approval); run on Fedora with the backend test suite.
 */
class PricingPromotionRegressionTest {

    @Test
    void percentOffUsesBigDecimalAndNeverGoesNegative() {
        BigDecimal result = PromotionMath.apply(new BigDecimal("10000"), BigDecimal.ONE,
                PromotionPricingMethod.PERCENT_OFF, new BigDecimal("100"), BigDecimal.ONE);
        assertEquals(0, BigDecimal.ZERO.compareTo(result));
    }

    @Test
    void amountOffClampsAtZeroAndMinQuantityGates() {
        assertEquals(0, BigDecimal.ZERO.compareTo(PromotionMath.apply(
                new BigDecimal("5000"), BigDecimal.ONE,
                PromotionPricingMethod.AMOUNT_OFF, new BigDecimal("9000"), BigDecimal.ONE)));
        assertEquals(0, new BigDecimal("5000").compareTo(PromotionMath.apply(
                new BigDecimal("5000"), BigDecimal.ONE,
                PromotionPricingMethod.AMOUNT_OFF, new BigDecimal("1000"), new BigDecimal("2"))));
    }

    @Test
    void invalidPromotionRuleIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> PromotionMath.validate(
                PromotionPricingMethod.PERCENT_OFF, new BigDecimal("101"), BigDecimal.ONE));
    }

    @Test
    void bestPriceSelectionIsDeterministicWithoutStacking() {
        var weak = candidate("promo-b", 0, PromotionConflictPolicy.BEST_PRICE,
                PromotionPricingMethod.PERCENT_OFF, "10");
        var strong = candidate("promo-a", 0, PromotionConflictPolicy.BEST_PRICE,
                PromotionPricingMethod.PERCENT_OFF, "25");
        var result = PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("10000"), BigDecimal.ONE,
                java.time.Instant.parse("2026-12-19T00:00:00Z"), List.of(weak, strong));
        assertTrue(result.isPresent());
        assertEquals("promo-a", result.get().candidate().promotion().getId());
        assertEquals(0, new BigDecimal("7500.00").compareTo(result.get().unitPriceAfterDiscount()));
    }

    @Test
    void mixedConflictPoliciesUseGlobalComparatorPriorityFirst() {
        // Đợt 5 Mục 10.1: khác policy không còn lỗi; PRIORITY thắng
        // BEST_PRICE theo comparator toàn cục bắc cầu.
        var a = candidate("promo-a", 0, PromotionConflictPolicy.BEST_PRICE,
                PromotionPricingMethod.PERCENT_OFF, "40");
        var b = candidate("promo-b", 0, PromotionConflictPolicy.PRIORITY,
                PromotionPricingMethod.PERCENT_OFF, "20");
        var result = PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("10000"), BigDecimal.ONE,
                java.time.Instant.parse("2026-12-19T00:00:00Z"), List.of(a, b));
        assertTrue(result.isPresent());
        assertEquals("promo-b", result.get().candidate().promotion().getId());
    }

    @Test
    void paginationIsClampedAndSortIsAllowlistedWithTieBreaker() {
        Pageable pageable = PricePageables.productSort(-3, 500, "merchantId;drop", "sideways");
        assertEquals(0, pageable.getPageNumber());
        assertEquals(100, pageable.getPageSize());
        List<String> properties = pageable.getSort().stream().map(Sort.Order::getProperty).toList();
        assertEquals(List.of("name", "productId"), properties);
    }

    @Test
    void ambiguousSameLevelPriceIsAnErrorNotAnArbitraryPick() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> PriceCalculationService.ambiguousPrice("first", "second"));
        assertTrue(ex.getMessage().contains("AMBIGUOUS_PRICE"));
    }

    private static PromotionSelection.Candidate candidate(String id, int priority,
            PromotionConflictPolicy policy, PromotionPricingMethod method, String value) {
        Promotion promotion = Promotion.builder()
                .id(id).priority(priority).conflictPolicy(policy)
                .status(com.posadvance.platform.price.internal.enums.PromotionStatus.PUBLISHED)
                .startsAt(java.time.Instant.parse("2026-12-18T00:00:00Z"))
                .endsAt(java.time.Instant.parse("2026-12-20T00:00:00Z")).build();
        PromotionItem item = PromotionItem.builder()
                .id(id + "-item").promotionId(id).merchantProductId("product-1")
                .unitCode("LON")
                .pricingMethod(method).value(new BigDecimal(value))
                .minQuantity(BigDecimal.ONE).build();
        return new PromotionSelection.Candidate(promotion, item);
    }
}
