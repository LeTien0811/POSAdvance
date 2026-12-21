package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.order.internal.dto.response.TaxAggregationResponse;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** ACC-2 v3 presentation only; consumes the same authorized, reconciled report projection as the UI. */
final class TaxSalesReportWorkbook {
    private static final String EMPTY = "—";
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss");
    private static final DateTimeFormatter AS_OF = DateTimeFormatter.ofPattern("dd/MM/uuuu HH:mm:ss (X)");
    private static final String DISCLAIMER =
            "Dữ liệu hỗ trợ tổng hợp và đối chiếu khai thuế GTGT — Không phải hồ sơ khai/nộp thuế chính thức";

    private TaxSalesReportWorkbook() {}

    static byte[] write(TaxAggregationResponse report, List<SalesTaxReportQueries.Detail> sales,
                        List<SalesTaxReportQueries.Detail> returns,
                        List<SalesTaxReportQueries.ExceptionRow> exceptions, Map<String, String> storeNames) {
        return write(report,sales,returns,exceptions,storeNames,List.of(),List.of());
    }

    static byte[] write(TaxAggregationResponse report, List<SalesTaxReportQueries.Detail> sales,
                        List<SalesTaxReportQueries.Detail> returns,List<SalesTaxReportQueries.ExceptionRow> exceptions,
                        Map<String,String> storeNames,List<SalesTaxReportQueries.DirectDetail> directSales,
                        List<SalesTaxReportQueries.DirectDetail> directReturns) {
        if (report.directTurnover()!=null) return combined(report,sales,returns,exceptions,storeNames,directSales,directReturns);
        var summary = summary(report);
        var details = details(report, sales, returns, storeNames);
        var review = review(report.period(), exceptions);
        return TaxSalesWorkbook.write(summary, details, review, List.of(
                summaryLayout(summary.size(), true, 0),
                detailLayout(11, details.size() - 1, details.size()),
                exceptionsLayout(exceptions.isEmpty())));
    }

    private static TaxSalesWorkbook.Layout summaryLayout(int creditEnd, boolean credit, int directSection) {
        var merges = new ArrayList<>(List.of("A1:I1", "A2:I2", "A4:I4", "B5:E5", "G5:I5", "B6:E6",
                "G6:I6", "B7:E7", "G7:I7"));
        if (credit) {
            merges.add("A9:I9");
            for (int row = 10; row <= 17; row++) mergeMetric(merges, row);
            merges.add("A19:I19");
            merges.add("A" + creditEnd + ":I" + creditEnd);
        }
        if (directSection > 0) {
            merges.add("A" + directSection + ":I" + directSection);
            for (int row = directSection + 1; row <= directSection + 6; row++) mergeMetric(merges, row);
        }
        return new TaxSalesWorkbook.Layout(0, credit ? 20 : 0, 0,
                List.of(28, 28, 16, 18, 18, 19, 24, 12, 12), merges);
    }

    private static void mergeMetric(List<String> merges, int row) {
        // Each of these three spans starts at an occupied cell and covers empty neighbors only.
        merges.add("A" + row + ":D" + row);
        merges.add("E" + row + ":F" + row);
        merges.add("G" + row + ":I" + row);
    }

    private static TaxSalesWorkbook.Layout detailLayout(int columns, int lastDataRow, int totalRow) {
        var last = columns == 13 ? "M" : "K";
        var merges = new ArrayList<>(List.of("A1:" + last + "1", "A2:" + last + "2"));
        if (totalRow > 0) merges.add("A" + totalRow + ":G" + totalRow);
        var widths = List.of(14, 23, 30, 24, 28, 24, 16, 18, 18, 18, 24, 18, 26);
        return new TaxSalesWorkbook.Layout(4, 4, lastDataRow, widths.subList(0, columns), merges);
    }

    private static TaxSalesWorkbook.Layout exceptionsLayout(boolean empty) {
        var merges = new ArrayList<>(List.of("A1:C1", "A2:C2"));
        if (empty) merges.add("A5:C5");
        return new TaxSalesWorkbook.Layout(0, 4, 0, List.of(30, 74, 18), merges);
    }

    private static List<List<?>> summary(TaxAggregationResponse r) {
        var t = r.totals();
        var rows = new ArrayList<List<?>>();
        rows.add(List.of(cell("BẢNG KÊ BÁN RA — TỔNG HỢP KỲ " + r.period(), TaxSalesWorkbook.TITLE)));
        rows.add(List.of(cell(DISCLAIMER, TaxSalesWorkbook.NOTE)));
        rows.add(List.of());
        rows.add(List.of(cell("1. THÔNG TIN CHUNG & PHẠM VI KỲ", TaxSalesWorkbook.BAND)));
        rows.add(Arrays.asList("Chuỗi Kinh Doanh", shown(r.merchantName()), null, null, null, "Kỳ kê khai", r.period()));
        rows.add(Arrays.asList("Phương pháp cấu hình", method(r.calculationMethod()), null, null, null, "Trạng thái kỳ",
                "ENDED".equals(r.periodStatus()) ? "Đã kết thúc" : "Đang diễn ra (số liệu tạm tính)"));
        rows.add(Arrays.asList("Khoảng cắt kỳ", shown(r.periodWindowLabel()), null, null, null,
                "Thời điểm xuất", date(r.periodAsOf(), AS_OF)));
        rows.add(List.of());
        rows.add(List.of(cell("2. KHẤU TRỪ — TỔNG HỢP TRONG KỲ (VND)", TaxSalesWorkbook.BAND)));
        rows.add(Arrays.asList(cell("Chỉ tiêu", 1), null, null, null, cell("Giá trị", 1), null, cell("Ghi chú đối chiếu", 1)));
        rows.add(metric("Tổng giá trị bán ra (đã gồm VAT)",t.customerPayable(),
                "Tổng các đơn đủ điều kiện có mốc thuế trong kỳ", false));
        rows.add(metric("Tổng giảm trừ bán ra (trả hàng đã duyệt)", t.returnsApprovedAmount().negate(),
                "Ghi âm theo chứng từ trả hàng duyệt trong kỳ", false));
        rows.add(metric("Tổng doanh thu bán ra thuần (đã gồm VAT)", t.netCustomerPayable(),
                "Bán ra trừ giảm trừ trong kỳ", true));
        rows.add(metric("VAT bán ra gộp", t.vatAmount(), "Tổng thuế GTGT trên các dòng hàng bán ra", false));
        rows.add(metric("VAT giảm trừ đã duyệt", t.returnsVatAmount().negate(),
                "Thuế GTGT giảm trừ theo ca trả hàng đã duyệt", false));
        rows.add(metric("Thuế GTGT đầu ra (TK 3331) — thuần", t.netVatAmount(),
                "Nhãn đối chiếu: VAT bán ra gộp trừ VAT giảm trừ", true));
        rows.add(Arrays.asList("Số chứng từ cần đối chiếu (ngoại lệ)", null, null, null, r.exceptionCount(), null,
                "Xem chi tiết tại tab 'Cần đối chiếu'"));
        rows.add(List.of());
        rows.add(List.of(cell("3. PHÂN BỔ BÁN RA THEO PHÂN LOẠI & MỨC THUẾ SUẤT", TaxSalesWorkbook.BAND)));
        rows.add(List.of("Phân loại thuế","Mã thuế suất","Thuế suất","Tiền tính thuế (VND)","VAT đầu ra (VND)",
                "Không chịu thuế","Ngoài phạm vi","Số dòng","Số đơn"));
        for (var c : r.classifications()) rows.add(Arrays.asList(category(c.taxCategory()), shown(c.taxRateCode()),
                cell(c.vatRate(), TaxSalesWorkbook.RATE), money(c.taxableRevenue()), money(c.vatAmount()),
                money(c.nonTaxableAmount()), money(c.outsideScopeAmount()),c.lineCount(),c.orderCount()));
        rows.add(List.of(cell("Lưu ý: Bảng trên chỉ phân bổ phần bán ra theo snapshot thuế suất. Giảm trừ trả hàng "
                + "chỉ tính ở mục tổng (Mục 2), không phân bổ theo mức thuế suất.", TaxSalesWorkbook.NOTE)));
        return rows;
    }

    private static List<?> metric(String label, BigDecimal value, String note, boolean net) {
        return Arrays.asList(cell(label, net ? TaxSalesWorkbook.NET_LABEL : 0), null, null, null,
                cell(value, net ? TaxSalesWorkbook.NET_MONEY : TaxSalesWorkbook.MONEY), null, note);
    }

    private static List<List<?>> details(TaxAggregationResponse r, List<SalesTaxReportQueries.Detail> sales,
                                        List<SalesTaxReportQueries.Detail> returns, Map<String, String> storeNames) {
        var rows = new ArrayList<List<?>>();
        rows.add(List.of(cell("CHI TIẾT BẢNG KÊ BÁN RA & GIẢM TRỪ — KỲ " + r.period(), TaxSalesWorkbook.TITLE)));
        rows.add(List.of(cell("Chuỗi Kinh Doanh: " + shown(r.merchantName()) + "  |  Múi giờ: " + r.periodZone()
                + "  |  Đơn vị tiền: VND (Bán ghi dương, Giảm trừ ghi âm)", TaxSalesWorkbook.NOTE)));
        rows.add(List.of());
        rows.add(List.of("Loại dòng","Ngày ghi nhận","Mã đơn hàng","Mã ca trả","Điểm Kinh Doanh",
                "Phân loại thuế","Mã thuế suất","Tiền trước thuế","VAT","Tổng cộng","Phương pháp"));
        var ordered = new ArrayList<>(sales);
        ordered.addAll(returns);
        ordered.sort(Comparator.comparing((SalesTaxReportQueries.Detail line) -> OffsetDateTime.parse(line.recordedAt()).toInstant())
                .thenComparing(SalesTaxReportQueries.Detail::kind)
                .thenComparing(SalesTaxReportQueries.Detail::orderCode, Comparator.nullsLast(Comparator.naturalOrder())));
        for (var line : ordered) {
            String store = line.storeId() == null ? EMPTY : shown(storeNames.getOrDefault(line.storeId(), line.storeId()));
            rows.add(Arrays.asList("SALE".equals(line.kind()) ? "Bán" : "Giảm trừ",date(line.recordedAt(), DATE_TIME),
                    shown(line.orderCode()),shown(line.returnCode()),store,shown(line.taxCategory()),
                    shown(line.taxRateCode()),money(line.beforeTax()),money(line.vat()),money(line.total()),"Khấu trừ"));
        }
        var totals = r.totals();
        rows.add(Arrays.asList(cell("TỔNG CỘNG THUẦN (" + ordered.size() + " dòng: " + sales.size()
                        + " bán ra, " + returns.size() + " giảm trừ)", TaxSalesWorkbook.NET_LABEL),
                null,null,null,null,null,null,
                cell(totals.netCustomerPayable().subtract(totals.netVatAmount()), TaxSalesWorkbook.NET_MONEY),
                cell(totals.netVatAmount(), TaxSalesWorkbook.NET_MONEY),
                cell(totals.netCustomerPayable(), TaxSalesWorkbook.NET_MONEY),"Khấu trừ"));
        return rows;
    }

    private static byte[] combined(TaxAggregationResponse r,List<SalesTaxReportQueries.Detail> sales,
            List<SalesTaxReportQueries.Detail> returns,List<SalesTaxReportQueries.ExceptionRow> exceptions,
            Map<String,String> stores,List<SalesTaxReportQueries.DirectDetail> directSales,
            List<SalesTaxReportQueries.DirectDetail> directReturns) {
        var s=summary(r);
        int creditEnd = s.size();
        if (!r.creditEvidence()) s=new ArrayList<>(s.subList(0,8));
        s.add(List.of());
        int directSection = s.size() + 1;
        s.add(List.of(cell("TRỰC TIẾP TRÊN DOANH THU (VND)",TaxSalesWorkbook.BAND)));
        var d=r.directTurnover();
        s.add(metric("Doanh thu bán ra",d.grossTurnoverAmount(),"Giá khách trả sau giảm giá; không cộng thuế của người bán",false));
        s.add(metric("Doanh thu giảm trừ",d.returnsTurnoverAmount().negate(),"Theo ngày duyệt trả hàng",false));
        s.add(metric("Doanh thu thuần",d.netTurnoverAmount(),"Chỉ chứng từ Trực tiếp",true));
        s.add(metric("VAT theo doanh thu của người bán",d.sellerVatAmount(),"Theo quy tắc đã lưu tại thời điểm bán",false));
        s.add(metric("VAT theo doanh thu giảm trừ",d.returnsSellerVatAmount().negate(),"Theo bằng chứng của đơn gốc",false));
        s.add(metric("VAT theo doanh thu thuần",d.netSellerVatAmount(),"Không cộng với VAT đầu ra của Khấu trừ",true));
        var rows=details(r,sales,returns,stores);
        rows.removeLast(); // no grand total across methods
        var heading=new ArrayList<Object>(rows.get(3));
        heading.add("VAT doanh thu (người bán)");heading.add("Phiên bản quy tắc");rows.set(3,heading);
        var direct=new ArrayList<>(directSales);direct.addAll(directReturns);
        direct.sort(Comparator.comparing(line->OffsetDateTime.parse(line.at()).toInstant()));
        for(var line:direct) {
            String store=line.storeId()==null?EMPTY:shown(stores.getOrDefault(line.storeId(),line.storeId()));
            rows.add(Arrays.asList(line.kind(),date(line.at(),DATE_TIME),shown(line.orderCode()),
                    shown(line.returnNo()),store,shown(line.activity()),null,null,null,money(line.turnover()),
                    "Trực tiếp trên doanh thu",money(line.sellerVat()),shown(line.rule())));
        }
        return TaxSalesWorkbook.write(s, rows, review(r.period(), exceptions), List.of(
                summaryLayout(creditEnd, r.creditEvidence(), directSection),
                detailLayout(13, rows.size(), 0),
                exceptionsLayout(exceptions.isEmpty())));
    }

    private static List<List<?>> review(String period, List<SalesTaxReportQueries.ExceptionRow> exceptions) {
        var rows = new ArrayList<List<?>>();
        rows.add(List.of(cell("DANH SÁCH CHỨNG TỪ CẦN ĐỐI CHIẾU (NGOẠI LỆ) — KỲ " + period, TaxSalesWorkbook.TITLE)));
        rows.add(List.of(cell("Các chứng từ thiếu mốc thuế, thiếu dữ liệu thuế đã lưu hoặc giảm trừ chưa đủ "
                + "bằng chứng sẽ liệt kê tại đây (không tự điền 0)", TaxSalesWorkbook.NOTE)));
        rows.add(List.of());
        rows.add(List.of("Mã chứng từ","Lý do không tính vào bảng kê","Số tiền liên quan (VND)"));
        if (exceptions.isEmpty()) rows.add(List.of(cell("✓ Không có chứng từ ngoại lệ cần đối chiếu trong kỳ "
                + period + ".", TaxSalesWorkbook.BAND)));
        for (var e : exceptions) rows.add(Arrays.asList(shown(e.code()),switch(e.reason()) {
            case "MISSING_TAX_POINT" -> "Thiếu mốc thuế; ngày tạo chỉ dùng để lọc đối chiếu";
            case "UNCLASSIFIED_LEGACY" -> "Chứng từ cũ chưa phân loại thuế";
            case "MISSING_REDUCTION_APPROVAL_TIME" -> "Thiếu thời điểm duyệt giảm trừ; ngày tạo chỉ dùng để lọc đối chiếu";
            case "MISSING_REDUCTION_EVIDENCE" -> "Thiếu bằng chứng giảm trừ hoặc VAT đã duyệt";
            default -> "Thiếu thông tin thuế đã lưu của đơn hoặc dòng hàng";
        },money(e.amount())));
        return rows;
    }

    private static String method(String value) {
        if ("CREDIT_METHOD".equals(value)) return "Khấu trừ";
        if ("DIRECT_METHOD".equals(value)) return "Trực tiếp";
        return shown(value);
    }

    private static String category(String raw) {
        if (raw == null) return EMPTY;
        return switch (raw) {
            case "TAXABLE_RATE" -> "Chịu thuế GTGT (TAXABLE_RATE)";
            case "ZERO_RATE" -> "Thuế suất 0% (ZERO_RATE)";
            case "NON_TAXABLE" -> "Không chịu thuế (NON_TAXABLE)";
            case "OUTSIDE_SCOPE" -> "Ngoài phạm vi (OUTSIDE_SCOPE)";
            default -> shown(raw);
        };
    }

    private static String shown(String value) {
        return value == null || value.isBlank() ? EMPTY : value;
    }

    private static String date(String value, DateTimeFormatter pattern) {
        return value == null || value.isBlank() ? EMPTY
                : OffsetDateTime.parse(value).atZoneSameInstant(SalesTaxReportPeriod.ZONE).format(pattern);
    }

    private static TaxSalesWorkbook.StyledCell money(BigDecimal value) {
        return cell(value, TaxSalesWorkbook.MONEY);
    }

    private static TaxSalesWorkbook.StyledCell cell(Object value, int style) {
        return new TaxSalesWorkbook.StyledCell(value, style);
    }
}
