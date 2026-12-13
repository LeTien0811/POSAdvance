package com.posadvance.platform.reporting;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/** RPT scope/cost tests (source only, NOT_RUN). */
class ProfitReportServiceTest {
    @Test void scopeBeforePagingAndCostHiddenWithoutPermission() {
        var rows = List.of(
            new ProfitReportService.Row("M1","S1",new BigDecimal("100"),new BigDecimal("80"),new BigDecimal("100"),new BigDecimal("60"),new BigDecimal("10")),
            new ProfitReportService.Row("M2","S2",new BigDecimal("999"),new BigDecimal("999"),new BigDecimal("999"),new BigDecimal("1"),BigDecimal.ZERO));
        var page = ProfitReportService.report(rows, "M1", null, false, 0, 10);
        assertEquals(1, page.totalInScope());
        assertNull(page.rows().get(0).cogs());
        assertNull(page.rows().get(0).grossProfit());
        assertEquals(0, new BigDecimal("80").compareTo(page.rows().get(0).cashIn()));
    }
}
