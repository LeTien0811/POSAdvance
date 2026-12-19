package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.price.api.PromotionEvaluationApi;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionItem;
import com.posadvance.platform.price.internal.entity.PromotionStore;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.repository.PromotionItemRepository;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import com.posadvance.platform.price.internal.repository.PromotionStoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Engine khuyến mãi Multi-UOM theo lô (Đợt 5 Commit 2a): ba query cố
 * định bất kể số dòng (chương trình PUBLISHED đang chạy của Chuỗi
 * Kinh Doanh, item theo promotionIds+productIds, Điểm áp dụng theo
 * promotionIds+storeId), guard rỗng không bắn SQL IN rỗng. Lõi chọn
 * thắng/trần 50%/rớt hạng ngân sách nằm ở {@link PromotionSelection}
 * dùng chung với đường quote, không có engine song song. Chỉ đọc
 * schema catalog_schema của chính module Price, không JOIN Pricing.
 */
@Service
@RequiredArgsConstructor
public class PromotionEvaluationService implements PromotionEvaluationApi {

    private final PromotionRepository promotionRepository;
    private final PromotionItemRepository promotionItemRepository;
    private final PromotionStoreRepository promotionStoreRepository;

    // --- Helper đặt trên luồng chính theo Coding Standards ---

    private static <T> List<T> nullSafe(List<T> rows) {
        return rows == null ? List.of() : rows;
    }

    private static PromotionEvaluationView view(PricedLineKey line,
                                                PromotionSelection.Evaluated evaluated) {
        Promotion promotion = evaluated.candidate().promotion();
        PromotionItem item = evaluated.candidate().item();
        return new PromotionEvaluationView(
                line.lineId(), line.productId(), line.unitCode(),
                promotion.getId(), promotion.getVersion(), item.getId(),
                promotion.getName(), item.getPricingMethod(), item.getValue(),
                item.getMinQuantity(), line.effectivePrice(),
                evaluated.nominalDiscount(), evaluated.appliedDiscount(),
                evaluated.estimatedLineDiscount(),
                evaluated.unitPriceAfterDiscount(),
                evaluated.cappedByLegalLimit(), promotion.isConcentratedProgram());
    }

    // --- Luồng nghiệp vụ chính ---

    @Override
    @Transactional(readOnly = true)
    public Map<String, PromotionEvaluationView> evaluateBatch(
            String merchantId, String storeId,
            Collection<PricedLineKey> lines, Instant atTime) {
        if (merchantId == null || merchantId.isBlank()
                || lines == null || lines.isEmpty()) {
            return Map.of();
        }
        List<PricedLineKey> evaluable = lines.stream()
                .filter(line -> line != null && line.isEvaluable())
                .toList();
        if (evaluable.isEmpty()) {
            return Map.of();
        }
        Instant at = atTime == null ? Instant.now() : atTime;

        // Query 1: chương trình PUBLISHED trong [startsAt, endsAt).
        Map<String, Promotion> promotions = new HashMap<>();
        for (Promotion promotion : nullSafe(
                promotionRepository.findActivePromotions(merchantId, at))) {
            if (promotion != null && promotion.getId() != null) {
                promotions.put(promotion.getId(), promotion);
            }
        }
        if (promotions.isEmpty()) {
            return Map.of();
        }

        // Query 2: Điểm Kinh Doanh áp dụng của chương trình STORE.
        Map<String, Set<String>> storeIdsByPromotion = new HashMap<>();
        if (storeId != null && !storeId.isBlank()) {
            for (PromotionStore row : nullSafe(promotionStoreRepository
                    .findByPromotionIdInAndStoreId(promotions.keySet(), storeId))) {
                storeIdsByPromotion
                        .computeIfAbsent(row.getPromotionId(), k -> new HashSet<>())
                        .add(row.getStoreId());
            }
        }
        // Phạm vi Chuỗi luôn xét; phạm vi Điểm chỉ khi đúng Điểm này.
        promotions.values().removeIf(promotion ->
                promotion.getScopeType() == PromotionScopeType.STORE
                        && !storeIdsByPromotion.containsKey(promotion.getId()));
        if (promotions.isEmpty()) {
            return Map.of();
        }

        // Query 3: item đúng product của các dòng (unit lọc ở lõi chọn).
        Set<String> productIds = new HashSet<>();
        evaluable.forEach(line -> productIds.add(line.productId()));
        Map<String, List<PromotionSelection.Candidate>> candidatesByProduct =
                new HashMap<>();
        for (PromotionItem item : nullSafe(promotionItemRepository
                .findByPromotionIdInAndMerchantProductIdIn(
                        promotions.keySet(), productIds))) {
            Promotion promotion = promotions.get(item.getPromotionId());
            if (promotion == null) continue;
            candidatesByProduct
                    .computeIfAbsent(item.getMerchantProductId(), k -> new ArrayList<>())
                    .add(new PromotionSelection.Candidate(promotion, item,
                            storeIdsByPromotion.getOrDefault(
                                    promotion.getId(), Set.of())));
        }
        if (candidatesByProduct.isEmpty()) {
            return Map.of();
        }

        Map<String, PromotionEvaluationView> result = new LinkedHashMap<>();
        for (PricedLineKey line : evaluable) {
            PromotionSelection.selectBest(storeId, line.productId(), line.unitCode(),
                            line.effectivePrice(), line.quantity(), at,
                            candidatesByProduct.getOrDefault(line.productId(), List.of()))
                    .ifPresent(evaluated ->
                            result.put(line.lineId(), view(line, evaluated)));
        }
        return result;
    }
}
