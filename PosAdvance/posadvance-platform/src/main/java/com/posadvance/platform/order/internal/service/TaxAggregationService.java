package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.accounting.api.JournalAccountBalanceApi;
import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.accounting.api.tax.TaxReportConfigurationApi;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.order.internal.dto.response.TaxAggregationResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** ACC-2: supporting sales schedule from tax and return snapshots, not a filing or journal. */
@Service
public class TaxAggregationService {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final SalesTaxReportQueries queries;
    private final JournalAccountBalanceApi journalBalances; // legacy reconciliation route only
    private final TaxReportConfigurationApi configuration;
    private final MerchantQueryApi merchants;
    private final Clock clock;
    private final int maxDetails;

    @Autowired
    TaxAggregationService(CurrentActorContextProvider actors, AuthorizationApi authorization,
                          SalesTaxReportQueries queries, JournalAccountBalanceApi journalBalances,
                          TaxReportConfigurationApi configuration, MerchantQueryApi merchants,
                          @Value("${app.tax.sales-report.max-detail-rows:20000}") int maxDetails) {
        this(actors,authorization,queries,journalBalances,configuration,merchants,Clock.systemUTC(),maxDetails);
    }

    TaxAggregationService(CurrentActorContextProvider actors, AuthorizationApi authorization,
                          SalesTaxReportQueries queries, JournalAccountBalanceApi journalBalances,
                          TaxReportConfigurationApi configuration, MerchantQueryApi merchants,
                          Clock clock,int maxDetails) {
        if (maxDetails<1 || maxDetails>1_048_571) // Excel limit minus title, subtitle, spacer, header and totals.
            throw new IllegalArgumentException("Invalid XLSX detail limit");
        this.actors=actors; this.authorization=authorization; this.queries=queries;
        this.journalBalances=journalBalances; this.configuration=configuration;
        this.merchants=merchants; this.clock=clock; this.maxDetails=maxDetails;
    }

    @Transactional(readOnly=true)
    public TaxReportConfigurationApi.Configuration reportConfiguration() {
        return configuration.effectiveConfiguration(requireTaxReportActor(),clock.instant());
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public TaxAggregationResponse aggregate(String period) {
        String merchant=requireTaxReportActor();
        var range=SalesTaxReportPeriod.parse(period);
        var now=clock.instant();
        var config=configuration.effectiveConfiguration(merchant,now);
        return report(merchant,range,now,config,exceptions(merchant,range));
    }

    /** Same report evidence/eligibility as XLSX, without requesting detail rows for a Word summary. */
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public TaxAggregationResponse aggregateForAssistantExport(String period) {
        String merchant=requireTaxReportActor();
        var range=SalesTaxReportPeriod.parse(period);
        var now=clock.instant();
        var config=configuration.effectiveConfiguration(merchant,now);
        var exceptions=exceptions(merchant,range);
        var report=report(merchant,range,now,config,exceptions);
        requireExportableReport(report,config,exceptions);
        return report;
    }

    private List<SalesTaxReportQueries.ExceptionRow> exceptions(String merchant,SalesTaxReportPeriod range) {
        var combined=new ArrayList<>(queries.exceptions(merchant,range));
        combined.addAll(queries.directExceptions(merchant,range));
        return List.copyOf(combined);
    }

    private TaxAggregationResponse report(String merchant, SalesTaxReportPeriod range, Instant now,
                TaxReportConfigurationApi.Configuration config,List<SalesTaxReportQueries.ExceptionRow> exceptions) {
        var gross=queries.gross(merchant,range);
        var returns=queries.reductions(merchant,range);
        var direct=queries.directTotals(merchant,range);
        TaxAggregationResponse.DirectTurnover turnover=(direct==null || direct.salesCount()+direct.returnCount()==0) ? null
                : new TaxAggregationResponse.DirectTurnover(direct.gross(),direct.sellerVat(),direct.returned(),
                        direct.returnedSellerVat(),direct.gross().subtract(direct.returned()),
                        direct.sellerVat().subtract(direct.returnedSellerVat()),direct.salesCount(),direct.returnCount());
        var totals=new TaxAggregationResponse.Totals(gross.taxable(),gross.vat(),gross.nonTaxable(),gross.outside(),
                gross.payable(),gross.count(),returns.count(),returns.amount(),returns.vat(),
                returns.amount().subtract(returns.vat()),gross.vat().subtract(returns.vat()),gross.payable().subtract(returns.amount()));
        var unclassified=exceptions.stream().filter(x->x.reason().equals("MISSING_SALE_SNAPSHOT")
                ||x.reason().equals("UNCLASSIFIED_LEGACY")).map(SalesTaxReportQueries.ExceptionRow::orderId).toList();
        long missingPoint=exceptions.stream().filter(x->x.reason().equals("MISSING_TAX_POINT")).count();
        long missingReturn=exceptions.stream().filter(x->x.reason().startsWith("MISSING_REDUCTION_")).count();
        var warnings=new ArrayList<>(List.of("SUPPORTING_DATA_ONLY_NOT_OFFICIAL_TAX_DECLARATION",
                "INPUT_TAX_NOT_INCLUDED_NO_ELIGIBLE_SOURCE_EVIDENCE"));
        if (!unclassified.isEmpty()) warnings.add("UNCLASSIFIED_ORDERS_EXCLUDED_FROM_TOTALS");
        if (missingPoint!=0) warnings.add("TAX_POINT_MISSING_ON_CALCULATED_ORDERS");
        if (missingReturn!=0) warnings.add("RETURNS_VAT_EVIDENCE_MISSING_NET_VAT_MAY_BE_OVERSTATED");
        if (returns.count()!=0) {
            warnings.add("RETURNS_NETTED_BY_RECOGNITION_DATE_APPROVED_AT_NOT_ORIGINAL_ORDER_PERIOD");
            warnings.add("CLASSIFICATIONS_ARE_GROSS_RETURNS_NETTED_AT_TOTALS_ONLY");
        }
        if (config.calculationMethod()==null) warnings.add("TAX_CONFIGURATION_MISSING");
        var completeness=new TaxAggregationResponse.Completeness(gross.count(),unclassified.size(),unclassified,
                missingPoint,gross.returned(),missingReturn,0,BigDecimal.ZERO,List.copyOf(warnings));
        return new TaxAggregationResponse(merchant,range.label(),range.type(),range.start().toString(),range.end().toString(),
                "DRAFT","SAVED_TAX_POINT_AND_RETURN_APPROVAL","MISSING",queries.classifications(merchant,range),
                totals,completeness,merchants.getMerchantSummary(merchant).map(MerchantSummaryDto::displayName).orElse(merchant),
                config.filingPeriod(),config.calculationMethod(),SalesTaxReportPeriod.ZONE.toString(),range.status(now),
                now.atZone(SalesTaxReportPeriod.ZONE).toOffsetDateTime().toString(),range.windowLabel(),exceptions.size(),gross.count()>0 || returns.count()>0,turnover);
    }

    public record WorkbookExport(String period,byte[] bytes) { }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public WorkbookExport exportXlsx(String period) {
        String merchant=requireTaxReportActor();
        var range=SalesTaxReportPeriod.parse(period);
        var now=clock.instant();
        var config=configuration.effectiveConfiguration(merchant,now);
        var exceptions=exceptions(merchant,range);
        var report=report(merchant,range,now,config,exceptions);
        requireExportableReport(report,config,exceptions);
        var sales=queries.salesDetails(merchant,range,maxDetails+1);
        if (sales.size()>maxDetails) throw exportLimit();
        int available=maxDetails-sales.size();
        var returns=queries.returnDetails(merchant,range,available+1);
        if (returns.size()>available) throw exportLimit();
        var directSales=report.directTurnover()==null ? List.<SalesTaxReportQueries.DirectDetail>of()
                : queries.directSalesDetails(merchant,range,available-returns.size()+1);
        if (directSales.size()>available-returns.size()) throw exportLimit();
        var directReturns=report.directTurnover()==null ? List.<SalesTaxReportQueries.DirectDetail>of()
                : queries.directReturnDetails(merchant,range,available-returns.size()-directSales.size()+1);
        if (directReturns.size()>available-returns.size()-directSales.size()) throw exportLimit();
        var names=new java.util.HashMap<String,String>();
        for (var store:merchants.findStoresByMerchantId(merchant))
            if (merchant.equals(store.merchantId()) && store.storeName()!=null) names.put(store.storeId(),store.storeName());
        return new WorkbookExport(range.label(), TaxSalesReportWorkbook.write(report, sales, returns, exceptions, names,directSales,directReturns));
    }

    private static void requireExportableReport(TaxAggregationResponse report,
            TaxReportConfigurationApi.Configuration config,List<SalesTaxReportQueries.ExceptionRow> exceptions) {
        if (report.directTurnover()==null && !report.creditEvidence() && exceptions.isEmpty()) {
            if ("DIRECT_METHOD".equals(config.calculationMethod()))
                throw new BusinessException("Kỳ chưa có chứng từ Trực tiếp có bằng chứng VAT theo doanh thu để xuất.",
                        HttpStatus.UNPROCESSABLE_ENTITY,"TAX_EXPORT_DIRECT_METHOD_UNSUPPORTED");
            if (!"CREDIT_METHOD".equals(config.calculationMethod()))
                throw new BusinessException("Chưa có cấu hình hay chứng từ đủ điều kiện xuất Excel.",
                        HttpStatus.UNPROCESSABLE_ENTITY,"TAX_EXPORT_CONFIGURATION_REQUIRED");
        }
    }

    private BusinessException exportLimit() {
        var formatted=java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("vi-VN")).format(maxDetails);
        return new BusinessException("Kỳ này vượt giới hạn "+formatted+" dòng chi tiết. Vui lòng chọn kỳ ngắn hơn.",
                HttpStatus.UNPROCESSABLE_ENTITY,"TAX_EXPORT_DETAIL_LIMIT_EXCEEDED");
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
     * Hai căn cứ kỳ khác nhau (mốc thuế đơn vs entry_date bút toán) nên chênh
     * lệch là tín hiệu rà soát, không tự điều chỉnh và không khẳng định thuế phải nộp.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public TaxReconciliation reconcile(String period) {
        TaxAggregationResponse agg = aggregate(period);
        SalesTaxReportPeriod range = SalesTaxReportPeriod.parse(period);
        // Tài khoản VAT đầu ra lấy từ mapping versioned qua hợp đồng Accounting,
        // không cố định 33311.
        var fromDate = range.start().toLocalDate();
        var toDate = range.end().toLocalDate();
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
                "PERIOD_BASIS_DIFFERS_TAX_POINT_VS_JOURNAL_ENTRY_DATE",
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
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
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
        return requireTaxReportContext().merchantId();
    }

    com.posadvance.platform.common.context.CurrentActorContext requireTaxReportContext() {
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
        return actor;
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
