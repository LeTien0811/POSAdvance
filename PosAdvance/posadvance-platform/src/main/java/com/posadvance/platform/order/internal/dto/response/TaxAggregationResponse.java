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
         * Mốc thuế đã lưu của đơn và ngày duyệt của ca trả là căn cứ của bảng kê hỗ trợ.
         */
        String recognitionBasis,
        /**
         * Chứng cứ thuế đầu vào: MISSING — hệ thống chưa có nguồn chứng từ đầu
         * vào hợp lệ đã xác minh, nên không khấu trừ/không khẳng định thuế phải nộp.
         */
        String inputTaxEvidence,
        List<Classification> classifications,
        Totals totals,
        Completeness completeness,
        String merchantName,
        String filingPeriod,
        String calculationMethod,
        String periodZone,
        String periodStatus,
        String periodAsOf,
        String periodWindowLabel,
        long exceptionCount, boolean creditEvidence, DirectTurnover directTurnover) {

    public TaxAggregationResponse(String merchantId,String period,String periodType,String periodFrom,
            String periodToExclusive,String status,String recognitionBasis,String inputTaxEvidence,
            List<Classification> classifications,Totals totals,Completeness completeness,String merchantName,
            String filingPeriod,String calculationMethod,String periodZone,String periodStatus,String periodAsOf,
            String periodWindowLabel,long exceptionCount) {
        this(merchantId,period,periodType,periodFrom,periodToExclusive,status,recognitionBasis,inputTaxEvidence,
                classifications,totals,completeness,merchantName,filingPeriod,calculationMethod,periodZone,
                periodStatus,periodAsOf,periodWindowLabel,exceptionCount,totals.orderCount()>0 || totals.returnCaseCount()>0,null);
    }

    public record DirectTurnover(BigDecimal grossTurnoverAmount,BigDecimal sellerVatAmount,
            BigDecimal returnsTurnoverAmount,BigDecimal returnsSellerVatAmount,
            BigDecimal netTurnoverAmount,BigDecimal netSellerVatAmount,long orderCount,long returnCaseCount) { }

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

    /**
     * Tổng toàn kỳ để đối soát với chứng từ nguồn. Các trường đầu là số gộp
     * (gross) của đơn trong kỳ; trả hàng được cấn trừ (netting) theo kỳ ghi
     * nhận giảm trừ (recognition date = approved_at của ReturnCase, BCR-03),
     * không theo kỳ của đơn gốc. {@code returnsNetAmount} là phần giảm trừ
     * chưa gồm VAT (approved - approvedVat) — chưa phân loại được vào
     * taxable/non-taxable/outside-scope vì approved_vat_amount lưu ở cấp case,
     * nên không suy diễn netTaxableRevenue. Chỉ netVatAmount và
     * netCustomerPayable là số ròng xác định được từ bằng chứng đã lưu.
     */
    public record Totals(
            BigDecimal taxableRevenue,
            BigDecimal vatAmount,
            BigDecimal nonTaxableAmount,
            BigDecimal outsideScopeAmount,
            BigDecimal customerPayable,
            long orderCount,
            /** Số ReturnCase đã duyệt ghi nhận giảm trừ trong kỳ. */
            long returnCaseCount,
            /** Tổng số tiền hoàn đã duyệt (gồm VAT) ghi nhận trong kỳ. */
            BigDecimal returnsApprovedAmount,
            /** Tổng VAT điều chỉnh đã duyệt (approved_vat_amount) trong kỳ. */
            BigDecimal returnsVatAmount,
            /** returnsApprovedAmount - returnsVatAmount. */
            BigDecimal returnsNetAmount,
            /** vatAmount - returnsVatAmount. */
            BigDecimal netVatAmount,
            /** customerPayable - returnsApprovedAmount. */
            BigDecimal netCustomerPayable) {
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
            /** Case trả hàng trong kỳ có approved_vat_amount = 0 nhưng đơn gốc có VAT:
             *  có thể là dữ liệu trước BCR-03/V5_101 chưa có bằng chứng VAT điều chỉnh. */
            long returnsVatEvidenceMissingCount,
            /** Đơn DEBT AWAITING_PAYMENT trong kỳ: đã ghi doanh thu phải thu/VAT ở sổ nhưng chưa vào tổng thuế (chưa PAID) — báo riêng, không tự đổi căn cứ kỳ. */
            long debtAwaitingPaymentOrderCount,
            BigDecimal debtAwaitingPaymentVatAmount,
            List<String> warnings) {
    }
}
