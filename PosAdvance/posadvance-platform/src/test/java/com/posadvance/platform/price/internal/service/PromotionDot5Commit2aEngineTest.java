package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.price.api.PromotionEvaluationApi;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionItem;
import com.posadvance.platform.price.internal.entity.PromotionStore;
import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;
import com.posadvance.platform.price.internal.repository.PromotionItemRepository;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import com.posadvance.platform.price.internal.repository.PromotionStoreRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Engine Multi-UOM Đợt 5 Commit 2a (Mục 7): tie-break từng tầng,
 * comparator toàn cục bắc cầu, Lon không áp Thùng, trần 50% clamp
 * DOWN, FIXED_PRICE >= giá bỏ qua, biên [startsAt, endsAt), rớt
 * hạng cạn ngân sách, empty guard và batch query cố định.
 * NOT_RUN phía Muse, Owner chạy local.
 */
class PromotionDot5Commit2aEngineTest {

    private static final Instant AT = Instant.parse("2026-12-19T03:00:00Z");

    // --- Helper dựng ứng viên đặt trên luồng chính ---

    private static Promotion promotion(String id, PromotionConflictPolicy policy, int priority,
                                       PromotionScopeType scope, String startsAt) {
        return Promotion.builder()
                .id(id).merchantId("m1").name(id).scopeType(scope)
                .status(PromotionStatus.PUBLISHED).conflictPolicy(policy)
                .priority(priority)
                .startsAt(Instant.parse(startsAt))
                .endsAt(Instant.parse("2026-12-25T00:00:00Z"))
                .budgetClaimedAmount(BigDecimal.ZERO)
                .build();
    }

    private static PromotionSelection.Candidate candidate(
            String id, PromotionConflictPolicy policy, int priority,
            PromotionScopeType scope, String unitCode,
            PromotionPricingMethod method, String value) {
        return candidate(id, policy, priority, scope, unitCode, method, value,
                "2026-12-18T00:00:00Z", Set.of("store-1"));
    }

    private static PromotionSelection.Candidate candidate(
            String id, PromotionConflictPolicy policy, int priority,
            PromotionScopeType scope, String unitCode,
            PromotionPricingMethod method, String value,
            String startsAt, Set<String> storeIds) {
        Promotion promotion = promotion(id, policy, priority, scope, startsAt);
        PromotionItem item = PromotionItem.builder()
                .id(id + "-item").promotionId(id).merchantProductId("product-1")
                .unitCode(unitCode).pricingMethod(method)
                .value(new BigDecimal(value)).minQuantity(BigDecimal.ONE).build();
        return new PromotionSelection.Candidate(promotion, item, storeIds);
    }

    private static String winnerId(List<PromotionSelection.Candidate> candidates,
                                   String unitCode, String price, String quantity) {
        return PromotionSelection.selectBest("store-1", "product-1", unitCode,
                        new BigDecimal(price), new BigDecimal(quantity), AT, candidates)
                .map(e -> e.candidate().promotion().getId()).orElse(null);
    }

    // --- Tie-break BEST_PRICE từng tầng ---

    @Test
    void bestPriceTieBreakLayers() {
        // Giảm lớn nhất thắng trước mọi tầng khác.
        assertEquals("big", winnerId(List.of(
                candidate("small", PromotionConflictPolicy.BEST_PRICE, 0,
                        PromotionScopeType.STORE, "LON", PromotionPricingMethod.PERCENT_OFF, "10"),
                candidate("big", PromotionConflictPolicy.BEST_PRICE, 9,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "20")),
                "LON", "10000", "1"));
        // Giảm bằng nhau: Điểm Kinh Doanh thắng Chuỗi Kinh Doanh.
        assertEquals("store", winnerId(List.of(
                candidate("merchant", PromotionConflictPolicy.BEST_PRICE, 0,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10"),
                candidate("store", PromotionConflictPolicy.BEST_PRICE, 9,
                        PromotionScopeType.STORE, "LON", PromotionPricingMethod.PERCENT_OFF, "10")),
                "LON", "10000", "1"));
        // Cùng phạm vi: priority cao hơn (số nhỏ hơn) thắng.
        assertEquals("prio", winnerId(List.of(
                candidate("low", PromotionConflictPolicy.BEST_PRICE, 5,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10"),
                candidate("prio", PromotionConflictPolicy.BEST_PRICE, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10")),
                "LON", "10000", "1"));
        // Cùng priority: startsAt sớm hơn thắng.
        assertEquals("early", winnerId(List.of(
                candidate("late", PromotionConflictPolicy.BEST_PRICE, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10",
                        "2026-12-19T00:00:00Z", Set.of()),
                candidate("early", PromotionConflictPolicy.BEST_PRICE, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10",
                        "2026-12-18T00:00:00Z", Set.of())),
                "LON", "10000", "1"));
        // Mọi tầng hòa: promotionId tăng dần thắng.
        assertEquals("promo-a", winnerId(List.of(
                candidate("promo-b", PromotionConflictPolicy.BEST_PRICE, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10"),
                candidate("promo-a", PromotionConflictPolicy.BEST_PRICE, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10")),
                "LON", "10000", "1"));
    }

    @Test
    void priorityTieBreakLayers() {
        // Priority cao hơn thắng kể cả giảm nhỏ hơn.
        assertEquals("prio", winnerId(List.of(
                candidate("big", PromotionConflictPolicy.PRIORITY, 5,
                        PromotionScopeType.STORE, "LON", PromotionPricingMethod.PERCENT_OFF, "40"),
                candidate("prio", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10")),
                "LON", "10000", "1"));
        // Cùng priority: Điểm thắng Chuỗi kể cả giảm nhỏ hơn.
        assertEquals("store", winnerId(List.of(
                candidate("merchant", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "40"),
                candidate("store", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.STORE, "LON", PromotionPricingMethod.PERCENT_OFF, "10")),
                "LON", "10000", "1"));
        // Cùng priority + phạm vi: giảm lớn nhất thắng.
        assertEquals("big", winnerId(List.of(
                candidate("small", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10"),
                candidate("big", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "20")),
                "LON", "10000", "1"));
    }

    @Test
    void globalComparatorIsTransitiveAcrossPolicies() {
        // Mọi bộ ba trộn BEST_PRICE/PRIORITY/phạm vi/priority/giảm:
        // a <= b và b <= c kéo theo a <= c, chống vỡ TimSort.
        List<PromotionSelection.Evaluated> evaluated = new ArrayList<>();
        String[] values = {"5", "10", "20", "40"};
        for (PromotionConflictPolicy policy : List.of(
                PromotionConflictPolicy.BEST_PRICE, PromotionConflictPolicy.PRIORITY)) {
            for (PromotionScopeType scope : PromotionScopeType.values()) {
                for (int priority : new int[]{0, 1, 5}) {
                    for (String value : values) {
                        String id = policy + "-" + scope + "-" + priority + "-" + value;
                        var c = candidate(id, policy, priority, scope, "LON",
                                PromotionPricingMethod.PERCENT_OFF, value);
                        PromotionSelection.selectBest("store-1", "product-1", "LON",
                                        new BigDecimal("10000"), BigDecimal.ONE, AT, List.of(c))
                                .ifPresent(evaluated::add);
                    }
                }
            }
        }
        var comparator = PromotionSelection.GLOBAL_COMPARATOR;
        for (var a : evaluated) {
            for (var b : evaluated) {
                assertEquals(Integer.signum(comparator.compare(a, b)),
                        -Integer.signum(comparator.compare(b, a)));
                for (var c : evaluated) {
                    if (comparator.compare(a, b) <= 0 && comparator.compare(b, c) <= 0) {
                        assertTrue(comparator.compare(a, c) <= 0,
                                "not transitive: " + a + " " + b + " " + c);
                    }
                }
            }
        }
        // Sắp xếp toàn bộ không ném lỗi comparator contract của TimSort.
        List<PromotionSelection.Evaluated> sorted = new ArrayList<>(evaluated);
        sorted.sort(comparator);
        assertEquals(evaluated.size(), sorted.size());
    }

    // --- Multi-UOM, phương thức, biên thời gian ---

    @Test
    void multiUomLonDoesNotApplyToThung() {
        var lon = candidate("lon", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10");
        assertEquals("lon", winnerId(List.of(lon), "LON", "10000", "1"));
        assertEquals(null, winnerId(List.of(lon), "THUNG", "240000", "1"));
    }

    @Test
    void stackingAndBuyXGetYOldDataNotApplied() {
        var stacking = candidate("stack", PromotionConflictPolicy.STACKING, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10");
        var buyX = candidate("buyx", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.BUY_X_GET_Y, "1");
        assertEquals(null, winnerId(List.of(stacking, buyX), "LON", "10000", "3"));
    }

    @Test
    void fixedPriceAtOrAboveEffectivePriceSkippedAndMinQuantityGates() {
        var fixedHigh = candidate("fixed", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.FIXED_PRICE, "10000");
        assertEquals(null, winnerId(List.of(fixedHigh), "LON", "10000", "1"));
        var minQty = candidate("minq", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.AMOUNT_OFF, "1000");
        minQty.item().setMinQuantity(new BigDecimal("3"));
        assertEquals(null, winnerId(List.of(minQty), "LON", "10000", "2"));
        assertEquals("minq", winnerId(List.of(minQty), "LON", "10000", "3"));
    }

    @Test
    void halfOpenTimeWindowAndPriceNotConfiguredAndZeroPrice() {
        var c = candidate("win", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10");
        Instant starts = c.promotion().getStartsAt();
        Instant ends = c.promotion().getEndsAt();
        // Đúng startsAt ăn, đúng endsAt hết hiệu lực.
        assertTrue(PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("10000"), BigDecimal.ONE, starts, List.of(c)).isPresent());
        assertTrue(PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("10000"), BigDecimal.ONE, ends, List.of(c)).isEmpty());
        // PRICE_NOT_CONFIGURED (giá null) không đánh giá; giá 0 không âm.
        assertTrue(PromotionSelection.selectBest("store-1", "product-1", "LON",
                null, BigDecimal.ONE, AT, List.of(c)).isEmpty());
        assertTrue(PromotionSelection.selectBest("store-1", "product-1", "LON",
                BigDecimal.ZERO, BigDecimal.ONE, AT, List.of(c)).isEmpty());
    }

    // --- Trần 50% ---

    @Test
    void legalCapClampsDownAndFlagsCapped() {
        // Giá 100.01 giảm 60%: danh nghĩa 60.01 (HALF_UP scale 2),
        // trần 50% DOWN = 50.00, tuyệt đối không vượt 50%.
        var c = candidate("cap", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "60");
        var result = PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("100.01"), BigDecimal.ONE, AT, List.of(c)).orElseThrow();
        assertEquals(0, new BigDecimal("60.01").compareTo(result.nominalDiscount()));
        assertEquals(0, new BigDecimal("50.00").compareTo(result.appliedDiscount()));
        assertTrue(result.cappedByLegalLimit());
        assertEquals(0, new BigDecimal("50.01").compareTo(result.unitPriceAfterDiscount()));
        // Đúng 50% trên giá lẻ: danh nghĩa HALF_UP 50.01 vẫn clamp DOWN 50.00.
        var exact = candidate("exact", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "50");
        var exactResult = PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("100.01"), BigDecimal.ONE, AT, List.of(exact)).orElseThrow();
        assertEquals(0, new BigDecimal("50.00").compareTo(exactResult.appliedDiscount()));
        // Chương trình tập trung được vượt trần, không gắn cờ capped.
        var concentrated = candidate("conc", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "60");
        concentrated.promotion().setConcentratedProgram(true);
        concentrated.promotion().setLegalReference("QD-01");
        var concResult = PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("10000"), BigDecimal.ONE, AT, List.of(concentrated)).orElseThrow();
        assertEquals(0, new BigDecimal("6000.00").compareTo(concResult.appliedDiscount()));
        assertFalse(concResult.cappedByLegalLimit());
    }

    // --- Rớt hạng cạn ngân sách ---

    @Test
    void budgetExhaustedFallsBackToNextPromotion() {
        // Ánh xạ Mục 10.2 sang ngân sách: chương trình mạnh còn
        // 1000 ngân sách nhưng dòng cần giảm 4000 nên bị lọc trước
        // chọn thắng, rơi xuống chương trình yếu còn ngân sách.
        var strong = candidate("strong", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "40");
        strong.promotion().setBudgetAmount(new BigDecimal("1000"));
        var weak = candidate("weak", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10");
        weak.promotion().setBudgetAmount(new BigDecimal("100000"));
        assertEquals("weak", winnerId(List.of(strong, weak), "LON", "10000", "1"));
        // Số lượng nhân vào ước tính: 10 lon giảm 1000/lon vượt ngân
        // sách 5000 còn lại dù một lon thì vừa.
        var limited = candidate("limited", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10");
        limited.promotion().setBudgetAmount(new BigDecimal("5000"));
        assertEquals("limited", winnerId(List.of(limited), "LON", "10000", "1"));
        assertEquals(null, winnerId(List.of(limited), "LON", "10000", "10"));
    }

    // --- Batch service: empty guard + query cố định ---

    @Test
    void evaluateBatchEmptyGuardAndFixedQueriesFor50Lines() {
        var promotions = mock(PromotionRepository.class);
        var items = mock(PromotionItemRepository.class);
        var stores = mock(PromotionStoreRepository.class);
        var service = new PromotionEvaluationService(promotions, items, stores);
        assertTrue(service.evaluateBatch("m1", "store-1", List.of(), AT).isEmpty());
        assertTrue(service.evaluateBatch("m1", "store-1", null, AT).isEmpty());
        verify(promotions, never()).findActivePromotions(any(), any());

        var c = candidate("promo", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.STORE, "LON", PromotionPricingMethod.PERCENT_OFF, "10");
        when(promotions.findActivePromotions("m1", AT))
                .thenReturn(List.of(c.promotion()));
        when(stores.findByPromotionIdInAndStoreId(any(), any()))
                .thenReturn(List.of(PromotionStore.builder()
                        .promotionId("promo").merchantId("m1").storeId("store-1").build()));
        when(items.findByPromotionIdInAndMerchantProductIdIn(any(), any()))
                .thenReturn(List.of(c.item()));
        List<PromotionEvaluationApi.PricedLineKey> lines = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            lines.add(new PromotionEvaluationApi.PricedLineKey(
                    "line-" + i, "product-1", "LON", new BigDecimal("10000"), BigDecimal.ONE));
        }
        // Dòng chưa cấu hình giá vắng mặt, không sinh giảm giả.
        lines.add(new PromotionEvaluationApi.PricedLineKey(
                "line-nc", "product-1", "LON", null, BigDecimal.ONE));
        var result = service.evaluateBatch("m1", "store-1", lines, AT);
        assertEquals(50, result.size());
        assertFalse(result.containsKey("line-nc"));
        assertEquals("LON", result.get("line-0").unitCode());
        assertEquals(0, new BigDecimal("1000.00")
                .compareTo(result.get("line-0").appliedDiscount()));
        // Ba query cố định cho 50 dòng, không N+1.
        verify(promotions, times(1)).findActivePromotions(any(), any());
        verify(stores, times(1)).findByPromotionIdInAndStoreId(any(), any());
        verify(items, times(1)).findByPromotionIdInAndMerchantProductIdIn(any(), any());
    }

    // --- Commit 4 bổ sung Mục 7: tầng tie-break còn thiếu, phạm vi,
    // trạng thái, clamp AMOUNT_OFF/FIXED_PRICE (tests NOT_RUN). ---

    @Test
    void priorityTieBreakStartsAtThenPromotionId() {
        // Cùng priority + phạm vi + mức giảm: startsAt sớm thắng,
        // hòa tiếp thì promotionId tăng dần thắng (tầng cuối PRIORITY).
        assertEquals("early", winnerId(List.of(
                candidate("late", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10",
                        "2026-12-19T00:00:00Z", Set.of()),
                candidate("early", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10",
                        "2026-12-18T00:00:00Z", Set.of())),
                "LON", "10000", "1"));
        assertEquals("promo-a", winnerId(List.of(
                candidate("promo-b", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10"),
                candidate("promo-a", PromotionConflictPolicy.PRIORITY, 1,
                        PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "10")),
                "LON", "10000", "1"));
    }

    @Test
    void storeScopeOtherStoreAndNonPublishedNotApplied() {
        // Phạm vi Điểm khác không áp cho Điểm đang bán; DRAFT và
        // CANCELLED không bao giờ vào engine dù khớp product/unit.
        var otherStore = candidate("other", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.STORE, "LON", PromotionPricingMethod.PERCENT_OFF, "40",
                "2026-12-18T00:00:00Z", Set.of("store-2"));
        assertEquals(null, winnerId(List.of(otherStore), "LON", "10000", "1"));
        var draft = candidate("draft", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "40");
        draft.promotion().setStatus(PromotionStatus.DRAFT);
        var cancelled = candidate("cancelled", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.PERCENT_OFF, "40");
        cancelled.promotion().setStatus(PromotionStatus.CANCELLED);
        assertEquals(null, winnerId(List.of(draft, cancelled), "LON", "10000", "1"));
    }

    @Test
    void amountOffAndFixedPriceClampAtLegalCap() {
        // Checkout clamp cả AMOUNT_OFF lẫn FIXED_PRICE dưới giá hiệu
        // lực khi mức giảm danh nghĩa vượt trần 50%, gắn capped.
        var amount = candidate("amount", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.AMOUNT_OFF, "60000");
        var amountResult = PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("100000"), BigDecimal.ONE, AT, List.of(amount)).orElseThrow();
        assertEquals(0, new BigDecimal("60000").compareTo(amountResult.nominalDiscount()));
        assertEquals(0, new BigDecimal("50000.00").compareTo(amountResult.appliedDiscount()));
        assertTrue(amountResult.cappedByLegalLimit());

        var fixed = candidate("fixed", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.FIXED_PRICE, "40000");
        var fixedResult = PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("100000"), BigDecimal.ONE, AT, List.of(fixed)).orElseThrow();
        assertEquals(0, new BigDecimal("60000").compareTo(fixedResult.nominalDiscount()));
        assertEquals(0, new BigDecimal("50000.00").compareTo(fixedResult.appliedDiscount()));
        assertTrue(fixedResult.cappedByLegalLimit());
        assertEquals(0, new BigDecimal("50000.00")
                .compareTo(fixedResult.unitPriceAfterDiscount()));

        // FIXED_PRICE trong trần: giảm đúng chênh lệch, không capped.
        var fixedOk = candidate("fixed-ok", PromotionConflictPolicy.BEST_PRICE, 0,
                PromotionScopeType.MERCHANT, "LON", PromotionPricingMethod.FIXED_PRICE, "80000");
        var fixedOkResult = PromotionSelection.selectBest("store-1", "product-1", "LON",
                new BigDecimal("100000"), BigDecimal.ONE, AT, List.of(fixedOk)).orElseThrow();
        assertEquals(0, new BigDecimal("20000").compareTo(fixedOkResult.appliedDiscount()));
        assertFalse(fixedOkResult.cappedByLegalLimit());
    }
}
