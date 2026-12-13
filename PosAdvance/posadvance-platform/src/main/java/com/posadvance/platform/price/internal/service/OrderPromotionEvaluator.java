package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.dto.OrderPromotionContracts.*;
import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Pure evaluation of trusted cart lines and authoritative rules. No persistence or authorization implied. */
public final class OrderPromotionEvaluator {
    private OrderPromotionEvaluator() {}
    private record Candidate(Rule rule, Selection selection) {}
    private static final Comparator<Candidate> PRIORITY = Comparator
            .comparingInt((Candidate c) -> c.rule().priority()).thenComparing(c -> c.rule().id());

    public static Optional<Selection> select(Context context, List<Line> lines, List<Rule> rules) {
        validateCart(context, lines);
        if (rules == null || rules.size() > 1000) throw invalid("ORDER_PROMOTION_RULES_INVALID");
        Set<String> seen = new HashSet<>();
        List<Candidate> candidates = new ArrayList<>();
        for (Rule rule : rules) {
            if (rule == null || blank(rule.id()) || !seen.add(rule.id())) throw invalid("ORDER_PROMOTION_DUPLICATE_RULE");
            if (!Objects.equals(context.merchantId(), rule.merchantId())) throw invalid("ORDER_PROMOTION_SCOPE_INVALID");
            if (!rule.published() || (!rule.storeIds().isEmpty() && !rule.storeIds().contains(context.storeId()))) continue;
            validateRule(rule);
            if (!Objects.equals(context.currencyCode(), rule.currencyCode())) continue;
            if (context.at().isBefore(rule.startsAt()) || !context.at().isBefore(rule.endsAt())) continue;
            Set<String> eligible = new LinkedHashSet<>();
            BigDecimal total = BigDecimal.ZERO;
            for (Line line : lines) {
                if (!line.discountEligible() || line.amountAfterItemPromotion().signum() == 0
                        || (!rule.productIds().isEmpty() && !rule.productIds().contains(line.merchantProductId()))
                        || (!rule.allowWithItemPromotion() && line.itemPromotionApplied())) continue;
                eligible.add(line.lineId());
                total = total.add(line.amountAfterItemPromotion());
            }
            if (eligible.isEmpty() || total.compareTo(rule.minimumEligibleTotal()) < 0) continue;
            BigDecimal raw = switch (rule.method()) {
                case PERCENT_OFF -> total.multiply(rule.value()).movePointLeft(2);
                case AMOUNT_OFF -> rule.value();
                case FIXED_PRICE -> throw invalid("ORDER_PROMOTION_FIXED_PRICE_UNSUPPORTED");
                case BUY_X_GET_Y -> throw invalid("ORDER_PROMOTION_BUY_X_GET_Y_UNSUPPORTED");
            };
            BigDecimal cap = total.min(rule.maximumDiscount() == null ? total : rule.maximumDiscount());
            BigDecimal discount = raw.min(cap).setScale(0, RoundingMode.HALF_UP)
                    .min(cap.setScale(0, RoundingMode.DOWN));
            if (discount.signum() == 0) continue;
            candidates.add(new Candidate(rule, new Selection(rule.id(), rule.version(), total, discount, eligible, rule.policy())));
        }
        if (candidates.isEmpty()) return Optional.empty();
        Policy policy = candidates.get(0).rule().policy();
        if (candidates.stream().anyMatch(c -> c.rule().policy() != policy)) throw conflict("ORDER_PROMOTION_POLICY_CONFLICT");
        if (policy == Policy.STACKING) throw conflict("ORDER_PROMOTION_STACKING_NOT_ENABLED");
        Comparator<Candidate> order = policy == Policy.PRIORITY ? PRIORITY :
                Comparator.comparing((Candidate c) -> c.selection().discount(), Comparator.reverseOrder()).thenComparing(PRIORITY);
        return candidates.stream().min(order).map(Candidate::selection);
    }

    public static void validateCart(Context context, List<Line> lines) {
        if (context == null || blank(context.merchantId()) || blank(context.storeId()) || context.at() == null
                || !"VND".equals(context.currencyCode()) || lines == null || lines.isEmpty() || lines.size() > 100)
            throw invalid("ORDER_PROMOTION_CART_INVALID");
        Set<String> ids = new HashSet<>();
        for (Line line : lines) {
            if (line == null || blank(line.lineId()) || !ids.add(line.lineId()) || blank(line.merchantProductId())
                    || line.quantity() == null || line.quantity().signum() <= 0
                    || line.quantity().precision() > 24 || line.quantity().scale() > 8
                    || !money(line.amountAfterItemPromotion())) throw invalid("ORDER_PROMOTION_LINE_INVALID");
        }
    }
    private static void validateRule(Rule r) {
        if (r.version() == null || r.version() < 0 || r.startsAt() == null || r.endsAt() == null
                || !r.startsAt().isBefore(r.endsAt()) || blank(r.currencyCode()) || r.method() == null
                || r.method() == PromotionPricingMethod.FIXED_PRICE || r.policy() == null || r.priority() < 0
                || !money(r.minimumEligibleTotal()) || !money(r.value())
                || (r.maximumDiscount() != null && !money(r.maximumDiscount()))
                || (r.method() == PromotionPricingMethod.PERCENT_OFF && r.value().compareTo(BigDecimal.valueOf(100)) > 0))
            throw invalid("ORDER_PROMOTION_RULE_INVALID");
    }
    private static boolean money(BigDecimal n) { return n != null && n.signum() >= 0 && n.precision() <= 24 && n.scale() <= 2 && n.scale() >= -12; }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static BusinessException invalid(String code) { return new BusinessException(code, HttpStatus.BAD_REQUEST); }
    private static BusinessException conflict(String code) { return new BusinessException(code, HttpStatus.CONFLICT); }
}
