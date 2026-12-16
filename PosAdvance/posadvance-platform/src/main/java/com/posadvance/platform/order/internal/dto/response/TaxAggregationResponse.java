package com.posadvance.platform.order.internal.dto.response;

import java.math.BigDecimal;
import java.util.List;

/**
 * Kết quả tổng hợp dữ liệu hỗ trợ khai thuế theo kỳ (WP-09).
 *
 * <p>Đây là dữ liệu hỗ trợ đối soát/khai thuế, KHÔNG phải tờ khai chính thức
 * và không khẳng định số thuế phải nộp cuối cùng. Mọi số tiền lấy từ snapshot
 * thuế đã ghi trên đơn/dòng hàng tại thời điểm giao dịch, không tính lại từ
 * cấu hình VAT hiện tại của sản phẩm.</p>
 */
public record TaxAggregationResponse(
        String merchantId,
        String period,
        String periodFrom,
        String periodToExclusive,
        String status,
        List<Classification> classifications,
        Totals totals,
        Completeness completeness) {

    /** Tổng hợp theo phân loại thuế của dòng hàng (tax_category + mã thuế suất snapshot). */
    public record Classification(
            String taxCategory,
            String taxRateCode,
            BigDecimal vatRate,
            BigDecimal taxableRevenue,
            BigDecimal vatAmount,
            BigDecimal nonTaxableAmount,
            BigDecimal outsideScopeAmount,
            long lineCount,
            long orderCount,
            List<String> sourceOrderIds) {
    }

    /** Tổng toàn kỳ để đối soát với chứng từ nguồn. */
    public record Totals(
            BigDecimal taxableRevenue,
            BigDecimal vatAmount,
            BigDecimal nonTaxableAmount,
            BigDecimal outsideScopeAmount,
            BigDecimal customerPayable,
            long orderCount) {
    }

    /**
     * Mức độ đầy đủ dữ liệu: đơn chưa tính thuế/chưa có tax point/trả hàng
     * được báo riêng, không âm thầm cộng vào tổng và không suy diễn miễn thuế.
     */
    public record Completeness(
            long eligibleOrderCount,
            long unclassifiedOrderCount,
            List<String> unclassifiedOrderIds,
            long missingTaxPointCount,
            long returnedOrAdjustedOrderCount,
            List<String> warnings) {
    }
}
