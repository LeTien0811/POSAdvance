package com.posadvance.platform.finance.internal.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.internal.exception.PaymentForbiddenException;
import com.posadvance.platform.finance.internal.service.BankConfigurationService;
import com.posadvance.platform.finance.internal.service.PaymentSearchService;
import com.posadvance.platform.finance.internal.service.PaymentService;
import com.posadvance.platform.finance.internal.service.TaxAndDashboardService;
import com.posadvance.platform.finance.internal.service.WebhookService;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Kiểm chứng boundary tenant & RequirePermission của FinanceController (/taxes/{storeID})
 * và PaymentController (/qr-code) sau khi vá lỗ hổng IDOR/thiếu phân quyền ở GRADUATION-10B.
 */
class FinanceControllerSecurityTest {

    private static final String SUBJECT = "sub-owner-1";
    private static final String ISSUER = "https://auth.test/realms/BanHangSo";
    private static final String MERCHANT_ID = "merchant-1";
    private static final String OWN_STORE = "store-own";
    private static final String FOREIGN_STORE = "store-foreign";

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private void bindActor(String merchantId, String scope, String type) {
        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "none")
                .subject(SUBJECT)
                .issuer(ISSUER)
                .claim("sub", SUBJECT)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of()));
        CurrentActorContext actor = new CurrentActorContext(
                scope, SUBJECT, "member-1", merchantId, type,
                null, null, null, null, null, null, null,
                ISSUER, "ACTIVE", null, null,
                "group-1", "working-1", "role-1");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(SecurityUtils.ATTR_CURRENT_ACTOR_CONTEXT, actor);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }

    @Test
    void getTaxesRequiresTaxReportPermissionAndRejectsForeignStore() throws Exception {
        Method m = FinanceController.class.getMethod("getTaxes", String.class);
        RequirePermission rp = m.getAnnotation(RequirePermission.class);
        assertNotNull(rp);
        assertEquals(TaxPermissions.TAX_REPORT, rp.action());
        assertEquals("FINANCE", rp.resourceType());
        assertEquals("storeID", rp.storeIdParam());

        bindActor(MERCHANT_ID, "GROUP", "GROUP_OWNER");
        var banks = mock(BankConfigurationService.class);
        var taxes = mock(TaxAndDashboardService.class);
        var merchants = mock(MerchantQueryApi.class);
        when(merchants.isStoreActive(MERCHANT_ID, FOREIGN_STORE)).thenReturn(false);
        when(merchants.isStoreActive(MERCHANT_ID, OWN_STORE)).thenReturn(true);
        when(taxes.getTaxHistory(OWN_STORE)).thenReturn(List.of());

        var controller = new FinanceController(banks, taxes, merchants);

        var forbidden = controller.getTaxes(FOREIGN_STORE);
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
        verifyNoInteractions(taxes);

        var ok = controller.getTaxes(OWN_STORE);
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        verify(taxes).getTaxHistory(OWN_STORE);
    }

    @Test
    void generateQrCodeRequiresPaymentPermissionAndRejectsCrossTenantStore() throws Exception {
        Method m = PaymentController.class.getMethod("generateQrCode", Map.class);
        RequirePermission rp = m.getAnnotation(RequirePermission.class);
        assertNotNull(rp);
        assertEquals(FinancePermissions.PAYMENT_OPERATION, rp.action());
        assertEquals("FINANCE", rp.resourceType());

        bindActor(MERCHANT_ID, "GROUP", "GROUP_OWNER");
        var paymentService = mock(PaymentService.class);
        var webhookService = mock(WebhookService.class);
        var paymentSearch = mock(PaymentSearchService.class);
        var merchants = mock(MerchantQueryApi.class);
        var auth = mock(AuthorizationApi.class);
        var controller = new PaymentController(paymentService, webhookService, paymentSearch, merchants, auth);

        when(merchants.isStoreActive(MERCHANT_ID, FOREIGN_STORE)).thenReturn(false);
        PaymentForbiddenException crossTenantEx = assertThrows(PaymentForbiddenException.class,
                () -> controller.generateQrCode(Map.of(
                        "storeId", FOREIGN_STORE,
                        "orderId", "ord-1",
                        "amount", "10000")));
        assertEquals(HttpStatus.FORBIDDEN, crossTenantEx.getStatus());
        verifyNoInteractions(paymentService);

        when(merchants.isStoreActive(MERCHANT_ID, OWN_STORE)).thenReturn(true);
        when(auth.checkStoreAccess(SUBJECT, OWN_STORE)).thenReturn(AuthorizationDecisionDto.deny("STORE_DENIED"));
        assertThrows(PaymentForbiddenException.class, () -> controller.generateQrCode(Map.of(
                "storeId", OWN_STORE,
                "orderId", "ord-1",
                "amount", "10000")));
        verifyNoInteractions(paymentService);

        when(auth.checkStoreAccess(SUBJECT, OWN_STORE))
                .thenReturn(AuthorizationDecisionDto.permit(MERCHANT_ID, "member-1", "GROUP_OWNER"));
        when(paymentService.generateQrCode(OWN_STORE, "ord-1", new BigDecimal("10000")))
                .thenReturn("https://pay.test/qr/1");
        var ok = controller.generateQrCode(Map.of(
                "storeId", OWN_STORE,
                "orderId", "ord-1",
                "amount", "10000"));
        assertEquals(HttpStatus.OK, ok.getStatusCode());
        assertEquals("https://pay.test/qr/1", ok.getBody().get("url"));
    }

    @Test
    void getPaymentSettingsRequiresPaymentDirectoryAndRejectsCrossMerchantStore() throws Exception {
        Method m = FinanceController.class.getMethod("getPaymentSettings", String.class);
        RequirePermission rp = m.getAnnotation(RequirePermission.class);
        assertNotNull(rp);
        assertEquals(FinancePermissions.PAYMENT_DIRECTORY, rp.action());
        assertEquals("FINANCE", rp.resourceType());
        assertEquals("storeID", rp.storeIdParam());

        bindActor(MERCHANT_ID, "STORE", "MERCHANT_STAFF");
        var banks = mock(BankConfigurationService.class);
        var taxes = mock(TaxAndDashboardService.class);
        var merchants = mock(MerchantQueryApi.class);
        when(merchants.isStoreActive(MERCHANT_ID, FOREIGN_STORE)).thenReturn(false);
        when(merchants.isStoreActive(MERCHANT_ID, OWN_STORE)).thenReturn(true);
        when(banks.getBankConfig(OWN_STORE)).thenThrow(
                new com.posadvance.platform.common.exception.BusinessException("NOT_FOUND", HttpStatus.NOT_FOUND));

        var controller = new FinanceController(banks, taxes, merchants);
        assertEquals(HttpStatus.FORBIDDEN, controller.getPaymentSettings(FOREIGN_STORE).getStatusCode());
        verifyNoInteractions(banks);

        assertEquals(HttpStatus.OK, controller.getPaymentSettings(OWN_STORE).getStatusCode());
        verify(banks).getBankConfig(OWN_STORE);
    }
}
