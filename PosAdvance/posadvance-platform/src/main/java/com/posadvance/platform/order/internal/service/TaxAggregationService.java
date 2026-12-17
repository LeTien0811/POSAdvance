package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.accounting.api.JournalAccountBalanceApi;
import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.order.internal.dto.response.TaxAggregationResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * WP-09 — Tổng hợp dữ liệu thuế theo kỳ cho Merchant trong WorkingContext.
 *
 * <p>Nguồn số liệu duy nhất là snapshot thuế đã lưu trên
 * {@code order_schema.orders} / {@code order_schema.order_items}
 * (V5_3: total_taxable_base, total_vat_amount, tax_category, tax_rate_code,
 * vat_rate, taxable_base, vat_amount, non_taxable_amount, outside_scope_amount).
 * Không tính lại thuế lịch sử từ cấu hình VAT hiện tại của sản phẩm, không
 * suy diễn KCT/KKKNT thành VAT 0%: các phân loại đó giữ nguyên tax_category
 * snapshot và số tiền non-taxable/outside-scope riêng.</p>
 *
 * <p>Chỉ đơn đã chốt tài chính (PAID/FULFILLED/COMPLETED theo OrderStatus) và
 * đã tính thuế (tax_calculation_status='CALCULATED', cùng tiêu chí
 * DraftTaxDataService) mới vào tổng. Đơn UNCLASSIFIED_LEGACY/FAILED_CLOSED
 * được liệt kê riêng ở completeness để đối soát, không cộng vào tổng.</p>
 *
 * <p>Trả hàng (BCR-03) được cấn trừ theo kỳ ghi nhận giảm trừ: ReturnCase đã
 * duyệt (refund_status APPROVED/PENDING_DISBURSEMENT/REFUNDED) với approved_at
 * trong kỳ, dùng approved_refund_amount/approved_vat_amount đã lưu — không
 * tính lại, không trừ vào kỳ của đơn gốc. Phân loại theo dòng vẫn là số gộp;
 * chỉ tổng VAT/khách phải trả có số ròng (xem Totals).</p>
 *
 * <p>Kỳ hỗ trợ tháng {@code YYYY-MM} và quý {@code YYYY-Qn} (n=1..4), lọc
 * theo created_at trong khoảng nửa mở [đầu kỳ, đầu kỳ sau). Đây CHƯA phải
 * căn cứ ghi nhận thuế chính thức: tax_point_at chưa được phê duyệt/xác minh
 * là căn cứ kỳ khai (BUS-12), vì vậy kết quả luôn ở trạng thái DRAFT và
 * response ghi rõ recognitionBasis kèm cảnh báo. Thuế đầu vào chưa có nguồn
 * chứng cứ hợp lệ đã xác minh nên inputTaxEvidence=MISSING, không khấu trừ
 * và không khẳng định số thuế phải nộp.</p>
 */
@Service
@RequiredArgsConstructor
public class TaxAggregationService {

    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final JdbcTemplate jdbc;
    // Đọc sổ kế toán qua hợp đồng Accounting sở hữu, không chạm accounting_schema.* trực tiếp.
    private final JournalAccountBalanceApi journalBalances;

    @Transactional(readOnly = true)
    public TaxAggregationResponse aggregate(String period) {
        String merchantId = requireTaxReportActor();
        PeriodRange range = parsePeriod(period);
        LocalDateTime from = range.from();
        LocalDateTime to = range.toExclusive();

        // Tổng hợp cấp dòng hàng theo phân loại thuế snapshot; order ids để truy vết chứng từ nguồn.
        List<TaxAggregationResponse.Classification> classifications = jdbc.query("""
                SELECT i.tax_category, i.tax_rate_code, i.vat_rate,
                       COALESCE(SUM(i.taxable_base), 0)        AS taxable_revenue,
                       COALESCE(SUM(i.vat_amount), 0)          AS vat_amount,
                       COALESCE(SUM(i.non_taxable_amount), 0)  AS non_taxable_amount,
                       COALESCE(SUM(i.outside_scope_amount), 0) AS outside_scope_amount,
                       COUNT(*)                                AS line_count,
                       COUNT(DISTINCT o.id)                    AS order_count,
                       ARRAY_AGG(DISTINCT o.id::text)          AS source_order_ids
                FROM order_schema.orders o
                JOIN order_schema.order_items i ON i.order_id = o.id
                WHERE o.merchant_id = ?
                  AND o.status IN ('PAID', 'FULFILLED', 'COMPLETED')
                  AND o.tax_calculation_status = 'CALCULATED'
                  AND o.created_at >= ? AND o.created_at < ?
                GROUP BY i.tax_category, i.tax_rate_code, i.vat_rate
                ORDER BY i.tax_category NULLS LAST, i.tax_rate_code NULLS LAST, i.vat_rate NULLS LAST
                """,
                (rs, rowNum) -> new TaxAggregationResponse.Classification(
                        rs.getString("tax_category"),
                        rs.getString("tax_rate_code"),
                        rs.getBigDecimal("vat_rate"),
                        rs.getBigDecimal("taxable_revenue"),
                        rs.getBigDecimal("vat_amount"),
                        rs.getBigDecimal("non_taxable_amount"),
                        rs.getBigDecimal("outside_scope_amount"),
                        rs.getLong("line_count"),
                        rs.getLong("order_count"),
                        toStringList(rs.getArray("source_order_ids"))),
                merchantId, Timestamp.valueOf(from), Timestamp.valueOf(to));

        // Tổng cấp đơn (gross) để đối soát chéo với tổng cấp dòng.
        var gross = jdbc.queryForObject("""
                SELECT COALESCE(SUM(total_taxable_base), 0)       AS taxable_revenue,
                       COALESCE(SUM(total_vat_amount), 0)         AS vat_amount,
                       COALESCE(SUM(total_non_taxable_amount), 0) AS non_taxable_amount,
                       COALESCE(SUM(total_outside_scope_amount), 0) AS outside_scope_amount,
                       COALESCE(SUM(total_amount), 0)             AS customer_payable,
                       COUNT(*)                                   AS order_count
                FROM order_schema.orders
                WHERE merchant_id = ?
                  AND status IN ('PAID', 'FULFILLED', 'COMPLETED')
                  AND tax_calculation_status = 'CALCULATED'
                  AND created_at >= ? AND created_at < ?
                """,
                (rs, rowNum) -> new Object[]{
                        rs.getBigDecimal("taxable_revenue"), rs.getBigDecimal("vat_amount"),
                        rs.getBigDecimal("non_taxable_amount"), rs.getBigDecimal("outside_scope_amount"),
                        rs.getBigDecimal("customer_payable"), rs.getLong("order_count")},
                merchantId, Timestamp.valueOf(from), Timestamp.valueOf(to));

        // Cấn trừ trả hàng theo kỳ ghi nhận (recognition date = approved_at,
        // thời điểm duyệt giảm trừ BCR-03), không theo created_at đơn gốc:
        // đơn bán kỳ trước, trả kỳ này thì giảm trừ thuộc kỳ này. Chỉ case đã
        // duyệt mới có recognition; REJECTED/PENDING_APPROVAL không cấn trừ.
        // Số tiền lấy từ snapshot đã duyệt, không tính lại từ cấu hình hiện tại.
        var returns = jdbc.queryForObject("""
                SELECT COUNT(*)                                   AS case_count,
                       COALESCE(SUM(approved_refund_amount), 0) AS approved_amount,
                       COALESCE(SUM(approved_vat_amount), 0)    AS vat_amount,
                       COUNT(*) FILTER (WHERE approved_vat_amount = 0
                           AND approved_refund_amount > 0
                           AND EXISTS (SELECT 1 FROM order_schema.orders o
                                       WHERE o.id = rc.order_id
                                         AND o.total_vat_amount > 0)) AS vat_evidence_missing
                FROM order_schema.return_cases rc
                WHERE rc.merchant_id = ?
                  AND rc.refund_status IN ('APPROVED', 'PENDING_DISBURSEMENT', 'REFUNDED')
                  AND rc.approved_at >= ? AND rc.approved_at < ?
                """,
                (rs, rowNum) -> new Object[]{
                        rs.getLong("case_count"), rs.getBigDecimal("approved_amount"),
                        rs.getBigDecimal("vat_amount"), rs.getLong("vat_evidence_missing")},
                merchantId, Timestamp.valueOf(from), Timestamp.valueOf(to));

        BigDecimal grossVat = (BigDecimal) gross[1];
        BigDecimal grossPayable = (BigDecimal) gross[4];
        BigDecimal returnsApproved = (BigDecimal) returns[1];
        BigDecimal returnsVat = (BigDecimal) returns[2];
        long returnsVatEvidenceMissing = (Long) returns[3];
        TaxAggregationResponse.Totals totals = new TaxAggregationResponse.Totals(
                (BigDecimal) gross[0], grossVat, (BigDecimal) gross[2], (BigDecimal) gross[3],
                grossPayable, (Long) gross[5],
                (Long) returns[0], returnsApproved, returnsVat,
                returnsApproved.subtract(returnsVat),
                grossVat.subtract(returnsVat),
                grossPayable.subtract(returnsApproved));

        // Đơn đã chốt tài chính nhưng chưa có snapshot thuế CALCULATED: báo riêng, không cộng tổng.
        List<String> unclassifiedIds = jdbc.queryForList("""
                SELECT id::text FROM order_schema.orders
                WHERE merchant_id = ?
                  AND status IN ('PAID', 'FULFILLED', 'COMPLETED')
                  AND tax_calculation_status <> 'CALCULATED'
                  AND created_at >= ? AND created_at < ?
                ORDER BY created_at, id
                """, String.class, merchantId, Timestamp.valueOf(from), Timestamp.valueOf(to));

        Long missingTaxPoint = jdbc.queryForObject("""
                SELECT COUNT(*) FROM order_schema.orders
                WHERE merchant_id = ?
                  AND status IN ('PAID', 'FULFILLED', 'COMPLETED')
                  AND tax_calculation_status = 'CALCULATED'
                  AND tax_point_at IS NULL
                  AND created_at >= ? AND created_at < ?
                """, Long.class, merchantId, Timestamp.valueOf(from), Timestamp.valueOf(to));

        // Đơn trong kỳ có dấu hiệu trả hàng (return_status khác NOT_RETURNED):
        // chỉ để đối soát độ phủ; số cấn trừ thật lấy theo approved_at ở trên,
        // hai tập này không nhất thiết trùng nhau (khác căn cứ kỳ).
        Long returned = jdbc.queryForObject("""
                SELECT COUNT(*) FROM order_schema.orders
                WHERE merchant_id = ?
                  AND status IN ('PAID', 'FULFILLED', 'COMPLETED')
                  AND return_status <> 'NOT_RETURNED'
                  AND created_at >= ? AND created_at < ?
                """, Long.class, merchantId, Timestamp.valueOf(from), Timestamp.valueOf(to));

        // Đơn bán ghi nợ chưa thu đủ: sổ kế toán đã ghi Nợ phải thu/Có doanh thu+VAT
        // tại checkout, nhưng tổng thuế chỉ gồm đơn PAID/FULFILLED/COMPLETED nên
        // VAT của chúng chưa vào tổng — đếm riêng để đối soát không lệch im lặng
        // và chặn kết luận matched ở reconcile(). Không tự đưa vào tổng vì căn
        // cứ kỳ/tax point chưa được phê duyệt.
        var debtAwaiting = jdbc.queryForObject("""
                SELECT COUNT(*) AS order_count,
                       COALESCE(SUM(total_vat_amount), 0) AS vat_amount
                FROM order_schema.orders
                WHERE merchant_id = ?
                  AND status = 'AWAITING_PAYMENT'
                  AND payment_method = 'DEBT'
                  AND tax_calculation_status = 'CALCULATED'
                  AND created_at >= ? AND created_at < ?
                """,
                (rs, rowNum) -> new Object[]{rs.getLong("order_count"), rs.getBigDecimal("vat_amount")},
                merchantId, Timestamp.valueOf(from), Timestamp.valueOf(to));
        long debtAwaitingCount = (Long) debtAwaiting[0];
        BigDecimal debtAwaitingVat = (BigDecimal) debtAwaiting[1];

        List<String> warnings = new ArrayList<>();
        warnings.add("SUPPORTING_DATA_ONLY_NOT_OFFICIAL_TAX_DECLARATION");
        warnings.add("PERIOD_FILTERED_BY_ORDER_CREATED_AT_TAX_POINT_NOT_VERIFIED_AS_FILING_BASIS");
        if (!unclassifiedIds.isEmpty()) {
            warnings.add("UNCLASSIFIED_ORDERS_EXCLUDED_FROM_TOTALS");
        }
        if (missingTaxPoint != null && missingTaxPoint > 0) {
            warnings.add("TAX_POINT_MISSING_ON_CALCULATED_ORDERS");
        }
        if (totals.returnCaseCount() > 0) {
            warnings.add("RETURNS_NETTED_BY_RECOGNITION_DATE_APPROVED_AT_NOT_ORIGINAL_ORDER_PERIOD");
            warnings.add("CLASSIFICATIONS_ARE_GROSS_RETURNS_NETTED_AT_TOTALS_ONLY");
        }
        if (returnsVatEvidenceMissing > 0) {
            // Case duyệt trước BCR-03/V5_101 có approved_vat_amount mặc định 0:
            // netVat có thể cao hơn thực tế, cần đối soát chứng từ điều chỉnh.
            warnings.add("RETURNS_VAT_EVIDENCE_MISSING_NET_VAT_MAY_BE_OVERSTATED");
        }
        if (debtAwaitingCount > 0) {
            warnings.add("DEBT_AWAITING_PAYMENT_ORDERS_EXCLUDED_FROM_TOTALS_VAT_RECOGNIZED_IN_LEDGER");
        }
        warnings.add("INPUT_TAX_NOT_INCLUDED_NO_ELIGIBLE_SOURCE_EVIDENCE");

        return new TaxAggregationResponse(
                merchantId,
                range.label(),
                range.periodType(),
                from.toString(),
                to.toString(),
                // Luôn DRAFT: chưa thỏa quy tắc ghi nhận/đối soát chính thức.
                "DRAFT",
                // Cảnh báo tường minh: created_at không phải tax point chính thức.
                "ORDER_CREATED_AT_NOT_OFFICIAL_TAX_POINT",
                // Chưa có chứng cứ thuế đầu vào hợp lệ đã xác minh.
                "MISSING",
                classifications,
                totals,
                new TaxAggregationResponse.Completeness(
                        totals == null ? 0 : totals.orderCount(),
                        unclassifiedIds.size(),
                        unclassifiedIds,
                        missingTaxPoint == null ? 0 : missingTaxPoint,
                        returned == null ? 0 : returned,
                        returnsVatEvidenceMissing,
                        debtAwaitingCount,
                        debtAwaitingVat,
                        List.copyOf(warnings)));
    }


    /**
     * Kết quả đối soát VAT tổng hợp với sổ kế toán trong kỳ.
     * journal33311NetCredit giữ tên cũ để tương thích API/FE hiện có nhưng là
     * phát sinh Có ròng của tài khoản VAT đầu ra theo mapping (vatAccountCodes),
     * không còn cố định 33311.
     */
    public record TaxReconciliation(String merchantId, String period, String status,
            BigDecimal aggregationVatAmount, BigDecimal journal33311NetCredit,
            BigDecimal difference, boolean matched, long journalEntryCount,
            List<String> vatAccountCodes, List<String> warnings) {}

    /**
     * Đối soát chỉ đọc: VAT đầu ra từ snapshot đơn (cùng tiêu chí aggregate)
     * so với phát sinh Có ròng tài khoản VAT đầu ra theo mapping versioned
     * (DEC-ACC-03) của bút toán POSTED, entry_date trong kỳ.
     * Hai căn cứ kỳ khác nhau (created_at đơn vs entry_date bút toán) nên chênh
     * lệch là tín hiệu rà soát, không tự điều chỉnh và không khẳng định thuế phải nộp.
     */
    @Transactional(readOnly = true)
    public TaxReconciliation reconcile(String period) {
        TaxAggregationResponse agg = aggregate(period);
        PeriodRange range = parsePeriod(period);
        // Tài khoản VAT đầu ra lấy từ mapping versioned qua hợp đồng Accounting,
        // không cố định 33311.
        var fromDate = range.from().toLocalDate();
        var toDate = range.toExclusive().toLocalDate();
        // Mọi mapping VAT hiệu lực tại bất kỳ thời điểm nào trong kỳ (kể cả
        // chỉ ở giữa kỳ), không chỉ tra đầu/cuối kỳ. Accounting liệt kê
        // mapping chồng lấn và chọn mapping thắng từng đoạn.
        var vatMappings = journalBalances.vatOutputAccountsEffective(
                agg.merchantId(), fromDate, toDate);
        var vatAccounts = vatMappings.stream()
                .map(JournalAccountBalanceApi.VatOutputAccount::accountCode)
                .collect(java.util.stream.Collectors.toCollection(
                        java.util.LinkedHashSet::new));
        // Một lần đọc gộp toàn bộ tập tài khoản: journalEntryCount là số
        // bút toán phân biệt, không cộng số đếm từng tài khoản (bút toán
        // chứa dòng trên nhiều tài khoản VAT sẽ bị đếm trùng).
        var movement = journalBalances.netCreditForAccounts(
                agg.merchantId(), vatAccounts, fromDate, toDate);
        BigDecimal journal = movement.netCredit();
        long entries = movement.journalEntryCount();
        // VAT ròng sau cấn trừ trả hàng ghi nhận trong kỳ: sổ kế toán cũng ghi
        // Nợ TK VAT đầu ra tại recognition (BCR-03) nên hai phía cùng căn cứ.
        BigDecimal vat = agg.totals().netVatAmount();
        BigDecimal diff = vat.subtract(journal);
        List<String> warnings = new ArrayList<>(List.of(
                "RECONCILIATION_ONLY_NOT_OFFICIAL_TAX_DECLARATION",
                "PERIOD_BASIS_DIFFERS_ORDER_CREATED_AT_VS_JOURNAL_ENTRY_DATE",
                "RETURNS_NETTED_BY_RECOGNITION_DATE_APPROVED_AT",
                "VAT_ACCOUNT_FROM_VERSIONED_POSTING_MAPPING"));
        if (diff.signum() != 0) warnings.add("VAT_AGGREGATION_JOURNAL_VAT_ACCOUNT_DIFFERENCE_REQUIRES_REVIEW");
        // Thiếu nguồn sổ: có đơn/VAT trong kỳ nhưng không bút toán VAT đầu ra nào.
        boolean missingJournalSource = entries == 0
                && (vat.signum() != 0 || agg.totals().orderCount() > 0);
        if (missingJournalSource) warnings.add("NO_POSTED_VAT_ACCOUNT_JOURNAL_IN_PERIOD");
        // Cảnh báo độ phủ từ aggregate: tổng bằng nhau (kể cả cùng bằng 0) không
        // đủ kết luận khớp khi còn đơn bị loại/thiếu tax point/trả hàng chưa cấn trừ.
        var completeness = agg.completeness();
        // Trả hàng đã cấn trừ theo recognition date nên không còn tự làm mất
        // độ phủ; chỉ thiếu bằng chứng VAT điều chỉnh mới chặn kết luận khớp.
        boolean coverageIncomplete = completeness.unclassifiedOrderCount() > 0
                || completeness.missingTaxPointCount() > 0
                || completeness.returnsVatEvidenceMissingCount() > 0
                || completeness.debtAwaitingPaymentOrderCount() > 0;
        if (coverageIncomplete) {
            warnings.add("COVERAGE_INCOMPLETE_TOTALS_NOT_RELIABLE_FOR_MATCH");
            completeness.warnings().stream()
                    .filter(w -> w.equals("UNCLASSIFIED_ORDERS_EXCLUDED_FROM_TOTALS")
                            || w.equals("TAX_POINT_MISSING_ON_CALCULATED_ORDERS")
                            || w.equals("RETURNS_VAT_EVIDENCE_MISSING_NET_VAT_MAY_BE_OVERSTATED")
                            || w.equals("DEBT_AWAITING_PAYMENT_ORDERS_EXCLUDED_FROM_TOTALS_VAT_RECOGNIZED_IN_LEDGER"))
                    .forEach(warnings::add);
        }
        boolean matched = diff.signum() == 0 && !missingJournalSource && !coverageIncomplete;
        if (vatMappings.size() > 1) {
            warnings.add("VAT_ACCOUNT_MAPPING_CHANGED_WITHIN_PERIOD");
        }
        return new TaxReconciliation(agg.merchantId(), agg.period(), agg.status(),
                vat, journal, diff, matched, entries,
                List.copyOf(vatAccounts), List.copyOf(warnings));
    }

    /** CSV dữ liệu hỗ trợ khai thuế; ghi rõ không phải tờ khai chính thức ở mọi dòng. */
    @Transactional(readOnly = true)
    public String exportCsv(String period) {
        TaxAggregationResponse r = aggregate(period);
        StringBuilder csv = new StringBuilder(
                "purpose,merchantId,period,periodType,status,recognitionBasis,inputTaxEvidence,"
                        + "taxCategory,taxRateCode,vatRate,taxableRevenue,vatAmount,"
                        + "nonTaxableAmount,outsideScopeAmount,lineCount,orderCount,sourceOrderIds\r\n");
        for (TaxAggregationResponse.Classification c : r.classifications()) {
            csv.append("SUPPORTING_DATA_FOR_TAX_DECLARATION_NOT_OFFICIAL_FILING,")
                    .append(cell(r.merchantId())).append(',')
                    .append(cell(r.period())).append(',')
                    .append(cell(r.periodType())).append(',')
                    .append(cell(r.status())).append(',')
                    .append(cell(r.recognitionBasis())).append(',')
                    .append(cell(r.inputTaxEvidence())).append(',')
                    .append(cell(c.taxCategory())).append(',')
                    .append(cell(c.taxRateCode())).append(',')
                    .append(cell(decimal(c.vatRate()))).append(',')
                    .append(cell(decimal(c.taxableRevenue()))).append(',')
                    .append(cell(decimal(c.vatAmount()))).append(',')
                    .append(cell(decimal(c.nonTaxableAmount()))).append(',')
                    .append(cell(decimal(c.outsideScopeAmount()))).append(',')
                    .append(c.lineCount()).append(',')
                    .append(c.orderCount()).append(',')
                    .append(cell(String.join(";", c.sourceOrderIds())))
                    .append("\r\n");
        }
        // Dòng cấn trừ trả hàng theo kỳ ghi nhận: số âm để cộng trực tiếp với
        // các dòng phân loại (gross) ra số ròng; sourceOrderIds để trống vì
        // chứng từ nguồn là ReturnCase, không phải đơn bán trong kỳ.
        var t = r.totals();
        if (t.returnCaseCount() > 0) {
            csv.append("SUPPORTING_DATA_FOR_TAX_DECLARATION_NOT_OFFICIAL_FILING,")
                    .append(cell(r.merchantId())).append(',')
                    .append(cell(r.period())).append(',')
                    .append(cell(r.periodType())).append(',')
                    .append(cell(r.status())).append(',')
                    .append(cell("RETURN_RECOGNITION_DATE_APPROVED_AT")).append(',')
                    .append(cell(r.inputTaxEvidence())).append(',')
                    .append(cell("RETURN_NETTING")).append(",,")
                    .append(',').append(cell(decimal(t.returnsNetAmount().negate()))).append(',')
                    .append(cell(decimal(t.returnsVatAmount().negate())))
                    .append(",0,0,0,").append(t.returnCaseCount()).append(',')
                    .append(cell(""))
                    .append("\r\n");
        }
        return csv.toString();
    }

    /** Merchant lấy từ WorkingContext/actor, không nhận merchantId từ client; kiểm tra quyền TAX_REPORT như DraftTaxDataService. */
    private String requireTaxReportActor() {
        var actor = actors.current();
        if (actor == null || actor.merchantId() == null || actor.membershipId() == null
                || actor.keycloakUserId() == null) {
            throw denied();
        }
        var decision = authorization.checkPermission(actor.merchantId(), actor.keycloakUserId(),
                TaxPermissions.TAX_REPORT);
        if (decision == null || !decision.allowed()
                || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) {
            throw denied();
        }
        return actor.merchantId();
    }

    /** Khoảng kỳ nửa mở [from, toExclusive) kèm nhãn chuẩn hóa và loại kỳ. */
    private record PeriodRange(String label, String periodType,
                               LocalDateTime from, LocalDateTime toExclusive) {
    }

    /**
     * Phân tích kỳ tháng {@code YYYY-MM} hoặc kỳ quý {@code YYYY-Qn} (n=1..4).
     * Quý bắt đầu từ tháng 1/4/7/10 và kéo dài 3 tháng. Định dạng khác bị
     * từ chối 400, không suy diễn kỳ từ dữ liệu không rõ ràng.
     */
    private static PeriodRange parsePeriod(String period) {
        if (period != null) {
            var quarter = java.util.regex.Pattern.compile("^(\\d{4})-Q([1-4])$")
                    .matcher(period.trim());
            if (quarter.matches()) {
                int year = Integer.parseInt(quarter.group(1));
                int q = Integer.parseInt(quarter.group(2));
                YearMonth start = YearMonth.of(year, (q - 1) * 3 + 1);
                return new PeriodRange(year + "-Q" + q, "QUARTER",
                        start.atDay(1).atStartOfDay(),
                        start.plusMonths(3).atDay(1).atStartOfDay());
            }
            try {
                YearMonth month = YearMonth.parse(period.trim());
                return new PeriodRange(month.toString(), "MONTH",
                        month.atDay(1).atStartOfDay(),
                        month.plusMonths(1).atDay(1).atStartOfDay());
            } catch (DateTimeParseException ignored) {
                // Rơi xuống lỗi 400 bên dưới với thông điệp thống nhất.
            }
        }
        throw new BusinessException("period must be YYYY-MM or YYYY-Qn (n=1..4)",
                HttpStatus.BAD_REQUEST);
    }

    private static List<String> toStringList(java.sql.Array array) throws java.sql.SQLException {
        if (array == null) {
            return List.of();
        }
        Object[] values = (Object[]) array.getArray();
        List<String> result = new ArrayList<>(values.length);
        for (Object value : values) {
            result.add(String.valueOf(value));
        }
        return List.copyOf(result);
    }

    private static String decimal(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    /** Chống CSV injection giống DraftTaxDataService.export. */
    private static String cell(String value) {
        String s = value == null ? "" : value;
        String lead = s.stripLeading();
        if (!lead.isEmpty() && "=+-@".indexOf(lead.charAt(0)) >= 0) {
            s = "'" + s;
        }
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static BusinessException denied() {
        return new BusinessException("Tax aggregation access denied", HttpStatus.FORBIDDEN);
    }
}
