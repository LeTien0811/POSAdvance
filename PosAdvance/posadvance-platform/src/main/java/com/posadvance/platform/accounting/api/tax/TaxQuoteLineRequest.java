package com.posadvance.platform.accounting.api.tax;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Line item input for tax quote calculation.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaxQuoteLineRequest {

    private String lineId;
    private String merchantProductId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;

    /**
     * Line amount after applying line-level promotions and allocated order discounts.
     */
    private BigDecimal lineAmount;
    private BigDecimal lineAmountBeforeDiscount;
    private BigDecimal allocatedDiscount;
    private TaxCategory taxCategory;

    /**
     * Phân loại VAT động của Product (Đợt 6, 6A-3): mã + treatment +
     * thuế suất do module Product sở hữu (VatClassificationApi),
     * caller đã xác minh ACTIVE/còn hiệu lực. Khi có mặt, Tax Core
     * đối chiếu và tính theo phân loại này thay vì suy từ rule theo
     * product; caller cũ để trống vẫn đi đường rule hiện hữu.
     * EXEMPT/NOT_DECLARED có ratePercent/rateFraction null tuyệt đối.
     */
    private String vatClassificationCode;
    private String vatTaxTreatment;
    private BigDecimal vatRatePercent;
    private BigDecimal vatRateFraction;
    private String vatEinvoiceTaxCode;

    private Boolean isTaxInclusive;
    private Boolean discountEligible;
}
