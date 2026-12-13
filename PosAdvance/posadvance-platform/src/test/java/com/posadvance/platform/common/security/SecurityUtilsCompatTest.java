package com.posadvance.platform.common.security;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests for the SecurityUtils compatibility surface.
 * Synthetic identities only; NOT_RUN in the authoring environment.
 */
class SecurityUtilsCompatTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    private static CurrentActorContext actor(String subject, String membershipId, String merchantId,
                                            String type, String storeId) {
        return new CurrentActorContext("MERCHANT", subject, membershipId, merchantId, type,
                MembershipDomain.MERCHANT, storeId, null, null, 1L, "assign-1", 1L,
                "https://issuer.example/realms/pos", "ACTIVE", null, null,
                "group-1", "working-1", "role-1");
    }

    private void authenticate(String subject) {
        Jwt jwt = Jwt.withTokenValue("synthetic")
                .header("alg", "RS256")
                .issuer("https://issuer.example/realms/pos")
                .subject(subject)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }

    @BeforeEach
    void setup() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void clear() {
        SecurityUtils.clearActorContextProviderForTest();
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void verifiedActorIdsAreReturned() {
        authenticate("user-1");
        SecurityUtils.registerActorContextProvider(
                () -> actor("user-1", "membership-1", "merchant-1", "MERCHANT_OWNER", "store-1"));
        assertEquals("merchant-1", SecurityUtils.getCurrentMerchantId());
        assertEquals("merchant-1", SecurityUtils.getCurrentMerchantIdOptional());
        assertEquals("membership-1", SecurityUtils.getCurrentMembershipId());
        assertEquals("store-1", SecurityUtils.getCurrentStoreId());
        assertEquals("user-1", SecurityUtils.getCurrentKeycloakUserId());
        assertEquals("user-1", SecurityUtils.getCurrentMemberId());
        assertTrue(SecurityUtils.isMerchantOwner());
        assertFalse(SecurityUtils.isSystemAdmin());
    }

    @Test
    void missingContextFailsClosed() {
        // No authentication, no provider, no cached actor.
        assertThrows(BusinessException.class, SecurityUtils::getCurrentMerchantId);
        assertThrows(BusinessException.class, SecurityUtils::getCurrentMerchantIdOptional);
        assertThrows(BusinessException.class, SecurityUtils::getCurrentMembershipId);
        assertThrows(BusinessException.class, SecurityUtils::getCurrentStoreId);
        assertThrows(BusinessException.class, SecurityUtils::getCurrentKeycloakUserId);
        assertFalse(SecurityUtils.isSystemAdmin());
        assertFalse(SecurityUtils.isMerchantOwner());
    }

    @Test
    void actorWithoutMerchantScopeOptionalIsNullButRequiredDenies() {
        authenticate("user-2");
        SecurityUtils.registerActorContextProvider(
                () -> actor("user-2", "membership-2", null, "MERCHANT_STAFF", null));
        assertNull(SecurityUtils.getCurrentMerchantIdOptional());
        assertNull(SecurityUtils.getCurrentStoreId());
        assertThrows(BusinessException.class, SecurityUtils::getCurrentMerchantId);
        assertFalse(SecurityUtils.isMerchantOwner());
    }

    @Test
    void crossTenantCachedActorIsRejected() {
        authenticate("user-1");
        // Cached actor belongs to another subject: must never be trusted.
        request.setAttribute(SecurityUtils.ATTR_CURRENT_ACTOR_CONTEXT,
                actor("other-user", "membership-x", "merchant-x", "MERCHANT_OWNER", "store-x"));
        assertThrows(BusinessException.class, SecurityUtils::getCurrentMerchantId);
    }

    @Test
    void providerActorSubjectMismatchIsRejected() {
        authenticate("user-1");
        SecurityUtils.registerActorContextProvider(
                () -> actor("other-user", "membership-x", "merchant-x", "MERCHANT_OWNER", null));
        assertThrows(BusinessException.class, SecurityUtils::getCurrentMerchantId);
        assertFalse(SecurityUtils.isMerchantOwner());
    }

    @Test
    void systemMembershipTypeIsRecognizedOnlyFromVerifiedActor() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").issuer("https://issuer.example/realms/pos").subject("sys-1").claim("realm_access", java.util.Map.of("roles", java.util.List.of("System"))).build();
        SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(jwt, java.util.List.of()));
        SecurityUtils.registerActorContextProvider(
                () -> new CurrentActorContext("SYSTEM", "sys-1", "sys-membership", null, "SYSTEM_ADMIN", MembershipDomain.SYSTEM, null, null, null, 1L, "assign-1", 1L, "https://issuer.example/realms/pos", "ACTIVE", null, null, null, "working-1", "role-1"));
        assertTrue(SecurityUtils.isSystemAdmin());
        assertNull(SecurityUtils.getCurrentMerchantIdOptional());
    }
}
