package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.accounting.api.tax.TaxCalculationMethod;
import com.posadvance.platform.accounting.api.tax.TaxQuoteRequest;
import com.posadvance.platform.accounting.api.tax.TaxResolutionException;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfile;
import com.posadvance.platform.accounting.internal.tax.resolver.TaxResolverImpl;
import com.posadvance.platform.accounting.internal.tax.strategy.CreditMethodTaxStrategy;
import com.posadvance.platform.accounting.internal.tax.strategy.DirectMethodTaxStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** TAX-UNLOCK-1: mã PROFILE_MISSING thống nhất phía giỏ; trực tiếp chặn rõ ràng. */
class TaxCalculationServiceImplTest {
    private static final Instant TAX_POINT = Instant.parse("2026-12-20T12:00:00Z");
    private TaxResolverImpl resolver;
    private DirectMethodTaxStrategy directStrategy;
    private TaxCalculationServiceImpl service;

    @BeforeEach
    void setUp() {
        resolver = mock(TaxResolverImpl.class);
        directStrategy = mock(DirectMethodTaxStrategy.class);
        service = new TaxCalculationServiceImpl(resolver, mock(CreditMethodTaxStrategy.class), directStrategy);
    }

    private TaxQuoteRequest request() {
        return TaxQuoteRequest.builder().merchantId("merchant-1").taxPointAt(TAX_POINT).build();
    }

    private TaxpayerProfile profile(TaxCalculationMethod method, Instant from, Instant to) {
        return TaxpayerProfile.builder().merchantId("merchant-1").calculationMethod(method)
                .effectiveFrom(from).effectiveTo(to).status("ACTIVE").build();
    }

    @Test
    void missingProfileFailClosedProfileMissing() {
        when(resolver.getProfile(eq("merchant-1"), any())).thenReturn(null);
        var ex = assertThrows(TaxResolutionException.class, () -> service.calculateTaxQuote(request()));
        assertEquals("PROFILE_MISSING", ex.getErrorCode());
    }

    @Test
    void notYetEffectiveProfileAlsoProfileMissing() {
        when(resolver.getProfile(eq("merchant-1"), any())).thenReturn(profile(
                TaxCalculationMethod.CREDIT_METHOD, TAX_POINT.plusSeconds(3600), null));
        var ex = assertThrows(TaxResolutionException.class, () -> service.calculateTaxQuote(request()));
        assertEquals("PROFILE_MISSING", ex.getErrorCode());
    }

    @Test
    void directMethodBlockedNotYetEnabled() {
        when(resolver.getProfile(eq("merchant-1"), any())).thenReturn(profile(
                TaxCalculationMethod.DIRECT_METHOD, TAX_POINT.minusSeconds(3600), null));
        var ex = assertThrows(TaxResolutionException.class, () -> service.calculateTaxQuote(request()));
        assertEquals("DIRECT_METHOD_NOT_YET_ENABLED", ex.getErrorCode());
        verifyNoInteractions(directStrategy);
    }
}
