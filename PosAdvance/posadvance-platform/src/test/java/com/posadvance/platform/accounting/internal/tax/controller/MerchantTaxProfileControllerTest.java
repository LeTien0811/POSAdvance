package com.posadvance.platform.accounting.internal.tax.controller;

import com.posadvance.platform.accounting.api.tax.TaxConfigurationResponse;
import com.posadvance.platform.accounting.internal.tax.service.MerchantTaxProfileService;
import com.posadvance.platform.accounting.internal.tax.service.TaxConfigurationService;
import com.posadvance.platform.accounting.internal.tax.service.TaxProfileDecisionService;
import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** TAX-UNLOCK-1: current 200 configured:false, configuration 201/200, API ghi cũ 410. */
class MerchantTaxProfileControllerTest {
    private TaxConfigurationService configuration;
    private MerchantTaxProfileController controller;

    @BeforeEach
    void setUp() {
        configuration = mock(TaxConfigurationService.class);
        controller = new MerchantTaxProfileController(
                mock(MerchantTaxProfileService.class), mock(TaxProfileDecisionService.class), configuration);
    }

    @Test
    void currentReturnsConfiguredFalse() {
        when(configuration.current(null)).thenReturn(
                TaxConfigurationResponse.notConfigured("merchant-1", "PROFILE_MISSING"));
        var body = controller.current(null);
        assertFalse(body.getData().configured());
        assertEquals("PROFILE_MISSING", body.getData().posSellingBlockedReason());
    }

    @Test
    void configureCreatedThenReplayOk() {
        byte[] raw = "{}".getBytes(StandardCharsets.UTF_8);
        UUID key = UUID.randomUUID();
        var response = TaxConfigurationResponse.notConfigured("merchant-1", null);
        when(configuration.configure(eq(raw), eq(key)))
                .thenReturn(new TaxConfigurationService.ConfigureResult(response, false));
        assertEquals(HttpStatus.CREATED, controller.configure(raw, key).getStatusCode());

        when(configuration.configure(eq(raw), eq(key)))
                .thenReturn(new TaxConfigurationService.ConfigureResult(response, true));
        assertEquals(HttpStatus.OK, controller.configure(raw, key).getStatusCode());
    }

    @Test
    void oldWriteApisGone410() {
        for (Runnable call : new Runnable[] {
                () -> controller.create(),
                () -> controller.revise("v-1"),
                () -> controller.decide() }) {
            var ex = assertThrows(BusinessException.class, call::run);
            assertEquals(HttpStatus.GONE, ex.getStatus());
            assertEquals("TAX_APPROVAL_WORKFLOW_REMOVED", ex.getErrorCode());
        }
    }
}
