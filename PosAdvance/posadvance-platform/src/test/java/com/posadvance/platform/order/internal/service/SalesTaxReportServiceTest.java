package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.accounting.api.JournalAccountBalanceApi;
import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.accounting.api.tax.TaxReportConfigurationApi;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SalesTaxReportServiceTest {
    private final CurrentActorContextProvider actors=mock(CurrentActorContextProvider.class);
    private final AuthorizationApi auth=mock(AuthorizationApi.class,RETURNS_DEEP_STUBS);
    private final SalesTaxReportQueries queries=mock(SalesTaxReportQueries.class);
    private final JournalAccountBalanceApi journals=mock(JournalAccountBalanceApi.class);
    private final TaxReportConfigurationApi config=mock(TaxReportConfigurationApi.class);
    private final MerchantQueryApi merchants=mock(MerchantQueryApi.class);
    private final Instant now=Instant.parse("2026-12-31T17:00:00Z");
    private final TaxAggregationService service=new TaxAggregationService(actors,auth,queries,journals,config,merchants,
            Clock.fixed(now,ZoneOffset.UTC),1);

    void allow(String method) {
        var actor=mock(CurrentActorContext.class);
        when(actor.keycloakUserId()).thenReturn("actor");
        when(actor.merchantId()).thenReturn("merchant-a");
        when(actor.membershipId()).thenReturn("membership-a");
        when(actors.current()).thenReturn(actor);
        var decision=auth.checkPermission("merchant-a","actor",TaxPermissions.TAX_REPORT);
        when(decision.allowed()).thenReturn(true);
        when(decision.merchantId()).thenReturn("merchant-a");
        when(decision.membershipId()).thenReturn("membership-a");
        when(config.effectiveConfiguration("merchant-a",now)).thenReturn(
                new TaxReportConfigurationApi.Configuration("QUARTERLY",method));
    }

    private static final BigDecimal ZERO=BigDecimal.ZERO;
    private static final SalesTaxReportPeriod PERIOD=SalesTaxReportPeriod.parse("2026-Q4");
    private void emptyProjection() {
        when(queries.gross("merchant-a",PERIOD)).thenReturn(new SalesTaxReportQueries.Gross(ZERO,ZERO,ZERO,ZERO,ZERO,0,0));
        when(queries.reductions("merchant-a",PERIOD)).thenReturn(new SalesTaxReportQueries.Reductions(ZERO,ZERO,0));
        when(queries.directTotals("merchant-a",PERIOD)).thenReturn(new SalesTaxReportQueries.DirectTotals(ZERO,ZERO,0,ZERO,ZERO,0));
    }

    @Test void creditReturnOnlySurvivesAlongsideDirectSale() throws Exception {
        allow("DIRECT_METHOD"); emptyProjection();
        when(queries.reductions("merchant-a",PERIOD)).thenReturn(new SalesTaxReportQueries.Reductions(BigDecimal.valueOf(110000),BigDecimal.valueOf(10000),1));
        when(queries.directTotals("merchant-a",PERIOD)).thenReturn(new SalesTaxReportQueries.DirectTotals(BigDecimal.valueOf(110000),BigDecimal.valueOf(1100),1,ZERO,ZERO,0));
        var aggregate=service.aggregate("2026-Q4");
        assertTrue(aggregate.creditEvidence());
        assertEquals(0,aggregate.totals().orderCount());
        assertEquals(1,aggregate.totals().returnCaseCount());
        assertEquals(BigDecimal.valueOf(-10000),aggregate.totals().netVatAmount());
        assertEquals(BigDecimal.valueOf(1100),aggregate.directTurnover().netSellerVatAmount());
        assertEquals(1,aggregate.directTurnover().orderCount());
        try(var zip=new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(service.exportXlsx("2026-Q4").bytes()))) {
            String summary=null;
            for(var e=zip.getNextEntry();e!=null;e=zip.getNextEntry()) if(e.getName().equals("xl/worksheets/sheet1.xml"))
                summary=new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            assertNotNull(summary);
            assertTrue(summary.contains("KHẤU TRỪ") && summary.contains("TRỰC TIẾP TRÊN DOANH THU"));
        }
    }

    @Test void noContextCannotReadConfigOrDownload() {
        assertEquals(403,assertThrows(BusinessException.class,service::reportConfiguration).getStatus().value());
        assertEquals(403,assertThrows(BusinessException.class,()->service.exportXlsx("2026-Q4")).getStatus().value());
        verifyNoInteractions(queries,journals,config,merchants);
    }

    @Test void noEvidenceDirectDoesNotExportAFabricatedWorkbook() {
        allow("DIRECT_METHOD");
        emptyProjection();
        assertEquals("QUARTERLY",service.reportConfiguration().filingPeriod());
        var ex=assertThrows(BusinessException.class,()->service.exportXlsx("2026-Q4"));
        assertEquals(422,ex.getStatus().value());
        assertEquals("TAX_EXPORT_DIRECT_METHOD_UNSUPPORTED",ex.getErrorCode());
        verify(queries,never()).directSalesDetails(anyString(),any(),anyInt());
        verifyNoInteractions(journals);
        verify(merchants, never()).findStoresByMerchantId(anyString());
    }

    @Test void invalidPeriodIsRejectedBeforeSql() {
        allow("CREDIT_METHOD");
        assertEquals(400,assertThrows(BusinessException.class,()->service.exportXlsx("2026-33")).getStatus().value());
        verifyNoInteractions(queries,journals,config,merchants);
    }

    @Test void onlyLimitPlusOneRowsRequestedNoPartialWorkbook() {
        allow("CREDIT_METHOD");
        emptyProjection();
        var line=new SalesTaxReportQueries.Detail("SALE","2026-10-01T00:00:00+07:00","ord",null,null,null,null,null,null,null);
        when(queries.salesDetails("merchant-a",SalesTaxReportPeriod.parse("2026-Q4"),2)).thenReturn(List.of(line,line));
        var ex=assertThrows(BusinessException.class,()->service.exportXlsx("2026-Q4"));
        assertEquals(422,ex.getStatus().value());
        assertEquals("TAX_EXPORT_DETAIL_LIMIT_EXCEEDED",ex.getErrorCode());
        assertTrue(ex.getMessage().contains("chọn kỳ ngắn hơn"));
        verify(queries).salesDetails("merchant-a",SalesTaxReportPeriod.parse("2026-Q4"),2);
        verify(queries,never()).returnDetails(anyString(),any(),anyInt());
        verifyNoInteractions(journals);
        verify(merchants, never()).findStoresByMerchantId(anyString());
    }
}
