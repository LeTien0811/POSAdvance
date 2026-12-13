package com.posadvance.platform.reporting;

import java.math.BigDecimal;
import java.util.List;

/**
 * RPT-01..02 (candidate ID): báo cáo lợi nhuận tách doanh thu bán hàng,
 * dòng tiền và sổ kế toán; lọc phạm vi trước phân trang/xuất; trường giá vốn
 * chỉ xuất hiện khi có quyền xem cost (không gửi rồi ẩn ở UI).
 */
public final class ProfitReportService {

    private ProfitReportService() {}

    public record Row(String merchantId, String storeId, BigDecimal netSales, BigDecimal cashIn,
                      BigDecimal ledgerRevenue, BigDecimal cogs, BigDecimal allocatedExpense) {}

    public record ReportRow(String storeId, BigDecimal netSales, BigDecimal cashIn,
                            BigDecimal ledgerRevenue, BigDecimal cogs, BigDecimal allocatedExpense,
                            BigDecimal grossProfit) {}

    public record Page(List<ReportRow> rows, int totalInScope) {}

    public static Page report(List<Row> rows, String merchantId, String storeId,
                              boolean canViewCost, int page, int size) {
        int boundedSize = Math.max(1, Math.min(size, 100));
        int boundedPage = Math.max(0, page);
        List<Row> scoped = (rows == null ? List.<Row>of() : rows).stream()
                .filter(r -> merchantId != null && merchantId.equals(r.merchantId()))
                .filter(r -> storeId == null || storeId.equals(r.storeId()))
                .toList();
        int from = Math.min(boundedPage * boundedSize, scoped.size());
        int to = Math.min(from + boundedSize, scoped.size());
        List<ReportRow> pageRows = scoped.subList(from, to).stream().map(r -> new ReportRow(
                r.storeId(), nz(r.netSales()), nz(r.cashIn()), nz(r.ledgerRevenue()),
                canViewCost ? nz(r.cogs()) : null,
                nz(r.allocatedExpense()),
                canViewCost ? nz(r.netSales()).subtract(nz(r.cogs())).subtract(nz(r.allocatedExpense())) : null
        )).toList();
        return new Page(pageRows, scoped.size());
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
