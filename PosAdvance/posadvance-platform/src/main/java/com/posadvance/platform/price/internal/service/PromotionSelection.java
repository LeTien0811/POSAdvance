package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionItem;
import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;

import org.springframework.http.HttpStatus;
import java.math.BigDecimal;
import java.util.*;

/** Deterministic selection; no mutation of prices or campaign records. */
public final class PromotionSelection {
    private PromotionSelection() {}
    public record Candidate(Promotion promotion, PromotionItem item) {}
    public record Applied(Candidate candidate, BigDecimal before, BigDecimal after) {}
    public record Result(BigDecimal unitPrice, List<Applied> applied) {
        public Result { applied = List.copyOf(applied); }
    }
    public static PromotionConflictPolicy policy(Promotion p) {
        return p.getConflictPolicy() == null ? PromotionConflictPolicy.BEST_PRICE : p.getConflictPolicy();
    }
    private static final Comparator<Candidate> ORDER = Comparator
        .comparingInt((Candidate c) -> Objects.requireNonNullElse(c.promotion().getPriority(), 0))
        .thenComparing(c -> c.promotion().getId());
    public static Result select(BigDecimal base, BigDecimal quantity, List<Candidate> candidates, boolean stackingEnabled) {
        if (base == null || base.signum() < 0 || quantity == null || quantity.signum() <= 0)
            throw new IllegalArgumentException("PRICE_INVALID_INPUT");
        List<Candidate> eligible = candidates.stream().filter(c -> price(base, quantity, c).compareTo(base) < 0).sorted(ORDER).toList();
        if (eligible.isEmpty()) return new Result(base, List.of());
        PromotionConflictPolicy policy = policy(eligible.get(0).promotion());
        if (eligible.stream().anyMatch(c -> policy(c.promotion()) != policy)) throw conflict("PROMOTION_POLICY_CONFLICT");
        if (policy != PromotionConflictPolicy.STACKING) {
            Candidate selected = policy == PromotionConflictPolicy.PRIORITY ? eligible.get(0) :
                eligible.stream().min(Comparator.comparing((Candidate c) -> price(base, quantity, c)).thenComparing(ORDER)).orElseThrow();
            BigDecimal after = price(base, quantity, selected);
            return new Result(after, List.of(new Applied(selected, base, after)));
        }
        if (!stackingEnabled) throw conflict("PROMOTION_STACKING_NOT_ENABLED");
        Map<String,List<Candidate>> groups = new LinkedHashMap<>();
        for (Candidate c : eligible) {
            String group = c.promotion().getStackingGroup();
            if (group == null || group.isBlank() || c.item().getPricingMethod() == PromotionPricingMethod.FIXED_PRICE)
                throw conflict("PROMOTION_INVALID_STACKING_RULE");
            groups.computeIfAbsent(group, k -> new ArrayList<>()).add(c);
        }
        BigDecimal current = base;
        List<Applied> applied = new ArrayList<>();
        // Group order is the first member's priority, then promotion ID. One winner per group.
        for (List<Candidate> group : groups.values()) {
            BigDecimal before = current;
            Candidate selected = group.stream().min(Comparator.comparing((Candidate c) -> price(before, quantity, c)).thenComparing(ORDER)).orElseThrow();
            current = price(before, quantity, selected);
            if (current.compareTo(before) < 0) applied.add(new Applied(selected, before, current));
        }
        return new Result(current, applied);
    }
    private static BigDecimal price(BigDecimal base, BigDecimal quantity, Candidate c) {
        return PromotionMath.apply(base, quantity, c.item().getPricingMethod(), c.item().getValue(), c.item().getMinQuantity());
    }
    private static BusinessException conflict(String code) { return new BusinessException(code, HttpStatus.CONFLICT); }
}
