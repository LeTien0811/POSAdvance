package com.posadvance.platform.catalog.api.dto;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Pure order-level Promotion evaluation contracts. Callers must supply
 * verified Merchant/Store context, trusted cart lines and authoritative
 * rules; these records do not imply authorization, usage reservation or
 * checkout commit. Rule time validity is half-open [startsAt, endsAt).
 * Empty store/product sets mean no Store/Product restriction within the
 * already verified Merchant scope.
 */
public final class OrderPromotionContracts {
    private OrderPromotionContracts() {
    }

    public enum Policy {
        BEST_PRICE,
        PRIORITY,
        STACKING
    }

    public record Context(
            String merchantId,
            String storeId,
            String currencyCode,
            LocalDateTime at) {
    }

    public record Line(
            String lineId,
            String merchantProductId,
            BigDecimal quantity,
            BigDecimal amountAfterItemPromotion,
            boolean discountEligible,
            boolean itemPromotionApplied) {
    }

    public record Rule(
            String id,
            Long version,
            String merchantId,
            boolean published,
            Set<String> storeIds,
            Set<String> productIds,
            boolean allowWithItemPromotion,
            BigDecimal minimumEligibleTotal,
            PromotionPricingMethod method,
            BigDecimal value,
            BigDecimal maximumDiscount,
            String currencyCode,
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            Policy policy,
            int priority) {

        public Rule {
            storeIds = Set.copyOf(Objects.requireNonNull(storeIds, "storeIds"));
            productIds = Set.copyOf(Objects.requireNonNull(productIds, "productIds"));
        }
    }

    public record Selection(
            String promotionId,
            Long promotionVersion,
            BigDecimal eligibleTotal,
            BigDecimal discount,
            Set<String> eligibleLineIds,
            Policy policy) {

        public Selection {
            eligibleLineIds = Set.copyOf(
                    Objects.requireNonNull(eligibleLineIds, "eligibleLineIds"));
        }
    }

    public record Allocation(
            String lineId,
            BigDecimal amountBeforeOrderDiscount,
            BigDecimal allocatedDiscount,
            BigDecimal amountAfterOrderDiscount) {
    }

    public record Result(
            Selection selection,
            BigDecimal totalBeforeOrderDiscount,
            BigDecimal totalDiscount,
            BigDecimal totalAfterOrderDiscount,
            List<Allocation> allocations) {

        public Result {
            allocations = List.copyOf(Objects.requireNonNull(allocations, "allocations"));
        }
    }
}
