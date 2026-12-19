package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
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
 * GRADUATION-10 regression: GROUP_OWNER phạm vi GROUP (nativeStore=false)
 * được quản trị giá tại các Store hoạt động thuộc Merchant đã phân giải,
 * nhưng vẫn bị từ chối fail-closed với Store thuộc tenant khác hoặc Staff
 * chưa được phân công Store.
 */
class PriceGroupOwnerAccessTest {

    private static final String SUBJECT = "sub-group-owner-1";
    private static final String ISSUER = "https://auth.test/realms/BanHangSo";
    private static final String MERCHANT_ID = "merchant-1";
    private static final String OWN_STORE_ID = "store-own-1";
    private static final String FOREIGN_STORE_ID = "store-foreign-2";

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private void bindActor(String scope, String type, boolean assignmentOwner, boolean nativeStore) {
        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "none")
                .subject(SUBJECT)
                .issuer(ISSUER)
                .claim("sub", SUBJECT)
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, java.util.List.of()));

        CurrentActorContext actor = new CurrentActorContext(
                scope, SUBJECT, "member-1", MERCHANT_ID, type,
                assignmentOwner ? null : com.posadvance.platform.common.context.MembershipDomain.STORE,
                nativeStore ? OWN_STORE_ID : null, null, null, null, null, null,
                ISSUER, "ACTIVE", null, null,
                "group-1", "working-1", "role-1");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(SecurityUtils.ATTR_CURRENT_ACTOR_CONTEXT, actor);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }

    @Test
    void groupOwnerCanAccessOwnActiveStorePriceAcrossBothPriceServices() throws Exception {
        bindActor("GROUP", "GROUP_OWNER", true, false);
        MerchantQueryApi merchantQueryApi = mock(MerchantQueryApi.class);
        when(merchantQueryApi.isStoreActive(MERCHANT_ID, OWN_STORE_ID)).thenReturn(true);

        PricingManagementService pricingSvc = new PricingManagementService(
                null, merchantQueryApi, null, null, null, null, null, null, null);
        BasePriceService baseSvc = new BasePriceService(
                null, null, null, null, merchantQueryApi, null, null);

        Method mPricing = PricingManagementService.class.getDeclaredMethod(
                "validateStoreAccess", String.class, String.class, String.class);
        mPricing.setAccessible(true);
        Method mBase = BasePriceService.class.getDeclaredMethod(
                "validateStoreAccess", String.class, String.class, String.class);
        mBase.setAccessible(true);

        assertDoesNotThrow(() -> mPricing.invoke(pricingSvc, MERCHANT_ID, "member-1", OWN_STORE_ID));
        assertDoesNotThrow(() -> mBase.invoke(baseSvc, MERCHANT_ID, "member-1", OWN_STORE_ID));
    }

    @Test
    void groupOwnerIsDeniedForForeignTenantStoreAndUnassignedStaffIsDenied() throws Exception {
        bindActor("GROUP", "GROUP_OWNER", true, false);
        MerchantQueryApi merchantQueryApi = mock(MerchantQueryApi.class);
        when(merchantQueryApi.isStoreActive(MERCHANT_ID, FOREIGN_STORE_ID)).thenReturn(false);

        PricingManagementService pricingSvc = new PricingManagementService(
                null, merchantQueryApi, null, null, null, null, null, null, null);
        Method mPricing = PricingManagementService.class.getDeclaredMethod(
                "validateStoreAccess", String.class, String.class, String.class);
        mPricing.setAccessible(true);

        InvocationTargetException ex1 = assertThrows(
                InvocationTargetException.class,
                () -> mPricing.invoke(pricingSvc, MERCHANT_ID, "member-1", FOREIGN_STORE_ID));
        BusinessException be1 = (BusinessException) ex1.getCause();
        // Đợt 4 Commit 2b: Điểm ngoài Chuỗi 404 anti-enumeration.
        assertEquals(HttpStatus.NOT_FOUND, be1.getStatus());

        bindActor("STORE", "STORE_STAFF", false, true);
        when(merchantQueryApi.isStoreActive(MERCHANT_ID, OWN_STORE_ID)).thenReturn(true);
        when(merchantQueryApi.isStoreAssignedAndActive("member-1", OWN_STORE_ID)).thenReturn(false);

        InvocationTargetException ex2 = assertThrows(
                InvocationTargetException.class,
                () -> mPricing.invoke(pricingSvc, MERCHANT_ID, "member-1", OWN_STORE_ID));
        BusinessException be2 = (BusinessException) ex2.getCause();
        assertEquals(HttpStatus.FORBIDDEN, be2.getStatus());
    }
}
