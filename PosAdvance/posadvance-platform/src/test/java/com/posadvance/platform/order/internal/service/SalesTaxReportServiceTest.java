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

    @Test void noContextCannotReadConfigOrDownload() {
        assertEquals(403,assertThrows(BusinessException.class,service::reportConfiguration).getStatus().value());
        assertEquals(403,assertThrows(BusinessException.class,()->service.exportXlsx("2026-Q4")).getStatus().value());
        verifyNoInteractions(queries,journals,config,merchants);
    }

    @Test void directDeniedBeforeFetchingData() {
        allow("DIRECT_METHOD");
        assertEquals("QUARTERLY",service.reportConfiguration().filingPeriod());
        var ex=assertThrows(BusinessException.class,()->service.exportXlsx("2026-Q4"));
        assertEquals(422,ex.getStatus().value());
        assertEquals("TAX_EXPORT_DIRECT_METHOD_UNSUPPORTED",ex.getErrorCode());
        verifyNoInteractions(queries,journals,merchants);
    }

    @Test void invalidPeriodIsRejectedBeforeSql() {
        allow("CREDIT_METHOD");
        assertEquals(400,assertThrows(BusinessException.class,()->service.exportXlsx("2026-33")).getStatus().value());
        verifyNoInteractions(queries,journals,config,merchants);
    }

    @Test void onlyLimitPlusOneRowsRequestedNoPartialWorkbook() {
        allow("CREDIT_METHOD");
        var line=new SalesTaxReportQueries.Detail("SALE","2026-10-01T00:00:00+07:00","ord",null,null,null,null,null,null,null);
        when(queries.salesDetails("merchant-a",SalesTaxReportPeriod.parse("2026-Q4"),2)).thenReturn(List.of(line,line));
        var ex=assertThrows(BusinessException.class,()->service.exportXlsx("2026-Q4"));
        assertEquals(422,ex.getStatus().value());
        assertEquals("TAX_EXPORT_DETAIL_LIMIT_EXCEEDED",ex.getErrorCode());
        assertTrue(ex.getMessage().contains("chọn kỳ ngắn hơn"));
        verify(queries).salesDetails("merchant-a",SalesTaxReportPeriod.parse("2026-Q4"),2);
        verifyNoMoreInteractions(queries);
        verifyNoInteractions(journals,merchants);
    }
}
