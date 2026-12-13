package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import java.util.Objects;

/** Target guard for user-facing pricing operations, not for trusted internal pricing SPI. */
@Component
@RequiredArgsConstructor
public class PricingTargetAccess {
    private final AuthorizationApi authorization;
    private final CurrentActorContextProvider actors;
    private final MerchantQueryApi merchants;

    public void require(String action, String resourceType, String resourceId, String merchantId, String storeId) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) throw denied();
        var actor = actors.current();
        if (actor == null || blank(merchantId) || blank(actor.membershipId()) || blank(actor.keycloakUserId())
                || !Objects.equals(merchantId, actor.merchantId())) throw denied();
        if (actor.nativeStore() && (storeId == null || !Objects.equals(actor.storeId(), storeId))) throw denied();
        if (storeId != null && (blank(storeId) || !merchants.isStoreActive(merchantId, storeId))) throw denied();
        var decision = authorization.authorize(action, resourceType, resourceId, merchantId, storeId);
        if (decision == null || !decision.allowed() || !Objects.equals(actor.membershipId(), decision.membershipId())
                || !Objects.equals(merchantId, decision.merchantId()) || !Objects.equals(actor.membershipType(), decision.membershipType())) throw denied();
        if (storeId != null) {
            var access = authorization.checkStoreAccess(actor.keycloakUserId(), storeId);
            if (access == null || !access.allowed() || !Objects.equals(actor.membershipId(), access.membershipId())
                    || !Objects.equals(merchantId, access.merchantId()) || !Objects.equals(actor.membershipType(), access.membershipType())) throw denied();
        }
    }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static BusinessException denied() { return new BusinessException("PRICING_TARGET_DENIED", HttpStatus.FORBIDDEN); }
}
