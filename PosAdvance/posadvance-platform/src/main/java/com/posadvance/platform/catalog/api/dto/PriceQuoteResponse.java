package com.posadvance.platform.catalog.api.dto;

import com.posadvance.platform.catalog.api.enums.PriceSource;
import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Price quote and frozen-quote evidence. Money is BigDecimal. A successful
 * quote carries Merchant/Store/Product scope, quantity, currency, source,
 * source price id/version and calculation time so Order/Cart can revalidate
 * it. {@code errorCode}/{@code errorMessage} are retained for existing
 * consumers that distinguish an error quote from a successful quote.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceQuoteResponse {
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    // Đơn vị bán của quote (Đợt 5 Multi-UOM): frozen snapshot giữ đúng
    // đơn vị đã quét, khuyến mãi Lon không áp Thùng. Quote cũ null.
    private String unitCode;
    private BigDecimal quantity;
    private BigDecimal baseUnitPrice;
    private BigDecimal unitPriceAfterDiscount;
    private BigDecimal lineSubtotal;
    private BigDecimal lineDiscountTotal;
    private BigDecimal lineTotal;
    private String currencyCode;
    private PriceSource priceSource;
    private String sourcePriceId;
    private Long priceVersion;
    private LocalDateTime calculatedAt;
    private PromotionDetails promotion;
    @Builder.Default
    private List<PromotionDetails> appliedPromotions = new ArrayList<>();
    private String errorCode;
    private String errorMessage;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PromotionDetails {
        private String promotionId;
        private Long promotionVersion;
        private String promotionItemId;
        private String name;
        private PromotionPricingMethod pricingMethod;
        private BigDecimal value;
        private BigDecimal minQuantity;
        private BigDecimal unitPriceBefore;
        private BigDecimal unitPriceAfter;
        // Snapshot khuyến mãi Đợt 5 theo một đơn vị bán: đơn vị áp dụng,
        // giảm danh nghĩa/thực áp (sau clamp trần 50%), cờ chạm trần pháp
        // lý và cờ chương trình tập trung. Quote cũ giữ null.
        private String unitCode;
        private BigDecimal nominalDiscount;
        private BigDecimal appliedDiscount;
        private Boolean cappedByLegalLimit;
        private Boolean concentratedProgram;
        private Boolean applied;
        private String reason;
    }
}
