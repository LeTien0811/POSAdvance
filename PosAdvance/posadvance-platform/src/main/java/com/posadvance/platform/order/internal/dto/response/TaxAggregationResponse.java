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
        /** Loại kỳ: MONTH (YYYY-MM) hoặc QUARTER (YYYY-Qn). */
        String periodType,
        String periodFrom,
        String periodToExclusive,
        /**
         * Luôn là DRAFT ở giai đoạn này: chưa thỏa quy tắc ghi nhận/đối soát
         * chính thức (BUS-12) nên không được coi là số liệu khai thuế cuối cùng.
         */
        String status,
        /**
         * Căn cứ xác định kỳ hiện tại kèm cảnh báo: lọc theo thời điểm tạo đơn
         * (created_at), KHÔNG phải thời điểm ghi nhận thuế chính thức
         * (tax point) — quy tắc tax point/kỳ khai chưa được phê duyệt/xác minh.
         */
        String recognitionBasis,
        /**
         * Chứng cứ thuế đầu vào: MISSING — hệ thống chưa có nguồn chứng từ đầu
         * vào hợp lệ đã xác minh, nên không khấu trừ/không khẳng định thuế phải nộp.
         */
        String inputTaxEvidence,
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
