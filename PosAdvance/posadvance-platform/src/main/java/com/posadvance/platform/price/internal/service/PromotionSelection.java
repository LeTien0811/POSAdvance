package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionItem;
import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Lõi chọn chương trình thắng duy nhất của engine Multi-UOM Đợt 5
 * Commit 2a. Không cộng dồn, không sửa giá/chương trình; caller lo
 * truy vấn theo lô và snapshot kết quả.
 *
 * <p><b>Comparator toàn cục bắc cầu (Mục 10.1).</b> Một bộ so sánh
 * duy nhất cho mọi cặp, kể cả khi conflictPolicy khác nhau, theo thứ
 * tự khóa từ điển (lexicographic) sau:</p>
 * <ol>
 *   <li>Nhóm policy: PRIORITY thắng BEST_PRICE khi hai chương trình
 *       khác policy cùng khớp một dòng (PRIORITY là khai báo ưu tiên
 *       tường minh, BEST_PRICE là mặc định); STACKING không vào
 *       engine nên không có hạng.</li>
 *   <li>Trong cùng policy PRIORITY: priority cao hơn (số priority
 *       nhỏ hơn thắng, giữ ngữ nghĩa hiện hữu của
 *       PromotionConflictPolicy) -&gt; phạm vi Điểm Kinh Doanh thắng
 *       Chuỗi Kinh Doanh -&gt; giảm thực áp lớn nhất -&gt; startsAt
 *       sớm nhất -&gt; promotionId tăng dần.</li>
 *   <li>Trong cùng policy BEST_PRICE: giảm thực áp lớn nhất -&gt;
 *       Điểm thắng Chuỗi -&gt; priority cao hơn (số nhỏ hơn) -&gt;
 *       startsAt sớm nhất -&gt; promotionId tăng dần.</li>
 * </ol>
 * <p>Vì khóa đầu tiên phân hoạch ứng viên theo policy và mỗi phân
 * hoạch được sắp toàn phần bởi các khóa còn lại (promotionId là khóa
 * cuối duy nhất), comparator là thứ tự toàn phần bắc cầu, an toàn
 * cho TimSort; test tính bắc cầu trên mọi bộ ba kèm theo commit.</p>
 *
 * <p><b>Rớt hạng cạn ngân sách (Mục 10.2 ánh xạ sang ngân sách
 * thật):</b> ứng viên có budgetAmount khác null mà
 * budgetClaimedAmount + giảm ước tính của dòng vượt budgetAmount bị
 * lọc trước khi chọn thắng, để rơi xuống chương trình hợp lệ kế
 * tiếp; race suất cuối lúc claim mới 409 PROMOTION_QUOTA_EXCEEDED.</p>
 *
 * <p><b>Trần 50%:</b> giảm thực áp clamp về
 * {@link PromotionMath#legalCapDiscount} (DOWN, scale tiền tệ 2) trừ
 * concentratedProgram; cappedByLegalLimit ghi lại khi clamp cắt giảm
 * danh nghĩa. FIXED_PRICE &gt;= giá hiệu lực bị bỏ qua, giá sau giảm
 * không bao giờ âm, giá hiệu lực 0 không sinh giảm.</p>
 */
public final class PromotionSelection {
    private PromotionSelection() {}

    /**
     * Ứng viên đã truy vấn theo lô; {@code storeIds} là các Điểm Kinh
     * Doanh chương trình phạm vi STORE áp dụng (rỗng với MERCHANT).
     */
    public record Candidate(Promotion promotion, PromotionItem item, Set<String> storeIds) {
        public Candidate {
            storeIds = storeIds == null ? Set.of() : Set.copyOf(storeIds);
        }

        public Candidate(Promotion promotion, PromotionItem item) {
            this(promotion, item, Set.of());
        }
    }

    /** Ứng viên đã tính giảm cho một dòng, sẵn sàng so sánh/snapshot. */
    public record Evaluated(Candidate candidate, BigDecimal nominalDiscount,
                            BigDecimal appliedDiscount, BigDecimal estimatedLineDiscount,
                            BigDecimal unitPriceAfterDiscount, boolean cappedByLegalLimit) {
    }

    public static PromotionConflictPolicy policy(Promotion p) {
        return p.getConflictPolicy() == null ? PromotionConflictPolicy.BEST_PRICE : p.getConflictPolicy();
    }

    // --- Helper đặt trên luồng chính theo Coding Standards ---

    private static int policyRank(PromotionConflictPolicy policy) {
        // PRIORITY (ưu tiên tường minh) xếp trước BEST_PRICE (mặc định)
        // khi hai chương trình khác policy cùng khớp một dòng.
        return policy == PromotionConflictPolicy.PRIORITY ? 0 : 1;
    }

    private static int scopeRank(Promotion promotion) {
        // Phạm vi Điểm Kinh Doanh cụ thể hơn nên thắng Chuỗi Kinh Doanh.
        return promotion.getScopeType() == PromotionScopeType.STORE ? 0 : 1;
    }

    private static int priorityOf(Promotion promotion) {
        return Objects.requireNonNullElse(promotion.getPriority(), 0);
    }

    private static int compareWithinPolicy(Evaluated a, Evaluated b,
                                           PromotionConflictPolicy policy) {
        Promotion pa = a.candidate().promotion();
        Promotion pb = b.candidate().promotion();
        int result;
        if (policy == PromotionConflictPolicy.PRIORITY) {
            result = Integer.compare(priorityOf(pa), priorityOf(pb));
            if (result != 0) return result;
            result = Integer.compare(scopeRank(pa), scopeRank(pb));
            if (result != 0) return result;
            result = b.appliedDiscount().compareTo(a.appliedDiscount());
            if (result != 0) return result;
        } else {
            result = b.appliedDiscount().compareTo(a.appliedDiscount());
            if (result != 0) return result;
            result = Integer.compare(scopeRank(pa), scopeRank(pb));
            if (result != 0) return result;
            result = Integer.compare(priorityOf(pa), priorityOf(pb));
            if (result != 0) return result;
        }
        result = Comparator.nullsLast(Instant::compareTo)
                .compare(pa.getStartsAt(), pb.getStartsAt());
        if (result != 0) return result;
        return Comparator.nullsLast(String::compareTo).compare(pa.getId(), pb.getId());
    }

    /**
     * Comparator toàn cục duy nhất: khóa đầu là nhóm policy
     * (PRIORITY trước BEST_PRICE), sau đó thứ tự tie-break của chính
     * policy đó. Xem javadoc lớp để rõ tính bắc cầu.
     */
    public static final Comparator<Evaluated> GLOBAL_COMPARATOR = (a, b) -> {
        PromotionConflictPolicy policyA = policy(a.candidate().promotion());
        PromotionConflictPolicy policyB = policy(b.candidate().promotion());
        int result = Integer.compare(policyRank(policyA), policyRank(policyB));
        if (result != 0) return result;
        return compareWithinPolicy(a, b, policyA);
    };

    private static String normalizeUnit(String unitCode) {
        return unitCode == null || unitCode.isBlank() ? null
                : unitCode.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean isEligible(Candidate candidate, String storeId,
                                      String productId, String unitCode, Instant atTime) {
        Promotion promotion = candidate.promotion();
        PromotionItem item = candidate.item();
        if (promotion == null || item == null) return false;
        // STACKING/BUY_X_GET_Y dữ liệu cũ đọc không vỡ nhưng không áp;
        // chặn ghi 400 thuộc Commit 2b.
        if (policy(promotion) == PromotionConflictPolicy.STACKING) return false;
        if (item.getPricingMethod() == null
                || item.getPricingMethod() == PromotionPricingMethod.BUY_X_GET_Y) return false;
        if (promotion.getStatus() != PromotionStatus.PUBLISHED) return false;
        if (promotion.getStartsAt() == null || promotion.getEndsAt() == null
                || atTime.isBefore(promotion.getStartsAt())
                || !atTime.isBefore(promotion.getEndsAt())) return false;
        if (promotion.getScopeType() == PromotionScopeType.STORE
                && (storeId == null || !candidate.storeIds().contains(storeId))) return false;
        // Item đúng cả product lẫn unit: Lon không áp Thùng, cấm wildcard.
        return Objects.equals(productId, item.getMerchantProductId())
                && Objects.equals(unitCode, normalizeUnit(item.getUnitCode()));
    }

    private static Optional<Evaluated> evaluate(Candidate candidate, BigDecimal effectivePrice,
                                                BigDecimal quantity) {
        Promotion promotion = candidate.promotion();
        PromotionItem item = candidate.item();
        BigDecimal minQuantity = item.getMinQuantity();
        if (minQuantity != null && quantity.compareTo(minQuantity) < 0) return Optional.empty();
        // FIXED_PRICE >= giá hiệu lực không phải giảm giá: bỏ qua,
        // không nâng giá và không snapshot chương trình thắng giả.
        if (item.getPricingMethod() == PromotionPricingMethod.FIXED_PRICE
                && (item.getValue() == null
                        || item.getValue().compareTo(effectivePrice) >= 0)) {
            return Optional.empty();
        }
        BigDecimal nominal;
        try {
            nominal = PromotionMath.nominalUnitDiscount(
                    effectivePrice, item.getPricingMethod(), item.getValue());
        } catch (IllegalArgumentException invalidRule) {
            // Luật lưu trữ bẩn (value âm/PERCENT_OFF > 100) không được
            // làm vỡ POS của mọi dòng; bỏ qua ứng viên, publish gate
            // Commit 2b chặn từ đường ghi.
            return Optional.empty();
        }
        if (nominal.signum() <= 0) return Optional.empty();
        BigDecimal applied = nominal;
        boolean capped = false;
        if (!promotion.isConcentratedProgram()) {
            BigDecimal cap = PromotionMath.legalCapDiscount(effectivePrice);
            if (nominal.compareTo(cap) > 0) {
                applied = cap;
                capped = true;
            }
        }
        if (applied.signum() <= 0) return Optional.empty();
        BigDecimal estimatedLineDiscount = applied.multiply(quantity)
                .setScale(PromotionMath.MONEY_SCALE, RoundingMode.HALF_UP);
        // Rớt hạng cạn ngân sách trước chọn thắng (ánh xạ Mục 10.2):
        // ngân sách còn lại không đủ cho dòng này thì ứng viên bị lọc.
        if (promotion.getBudgetAmount() != null) {
            BigDecimal claimed = Objects.requireNonNullElse(
                    promotion.getBudgetClaimedAmount(), BigDecimal.ZERO);
            if (claimed.add(estimatedLineDiscount)
                    .compareTo(promotion.getBudgetAmount()) > 0) {
                return Optional.empty();
            }
        }
        BigDecimal after = effectivePrice.subtract(applied).max(BigDecimal.ZERO);
        return Optional.of(new Evaluated(candidate, nominal, applied,
                estimatedLineDiscount, after, capped));
    }

    // --- Luồng nghiệp vụ chính ---

    /**
     * Chọn tối đa một chương trình thắng cho một dòng đã có giá hiệu
     * lực. {@code effectivePrice} null (PRICE_NOT_CONFIGURED), giá âm,
     * số lượng không dương hoặc thiếu khóa product/unit đều trả rỗng
     * tường minh thay vì suy diễn.
     */
    public static Optional<Evaluated> selectBest(String storeId, String productId,
                                                 String unitCode, BigDecimal effectivePrice,
                                                 BigDecimal quantity, Instant atTime,
                                                 Collection<Candidate> candidates) {
        String normalizedUnit = normalizeUnit(unitCode);
        if (productId == null || productId.isBlank() || normalizedUnit == null
                || effectivePrice == null || effectivePrice.signum() < 0
                || quantity == null || quantity.signum() <= 0
                || candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        Instant at = atTime == null ? Instant.now() : atTime;
        return candidates.stream()
                .filter(c -> isEligible(c, storeId, productId, normalizedUnit, at))
                .map(c -> evaluate(c, effectivePrice, quantity))
                .flatMap(Optional::stream)
                .min(GLOBAL_COMPARATOR);
    }
}
