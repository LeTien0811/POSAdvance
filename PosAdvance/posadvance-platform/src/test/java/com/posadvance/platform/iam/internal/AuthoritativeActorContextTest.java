package com.posadvance.platform.iam.internal;

import com.posadvance.platform.common.context.ApprovedExecutionActorApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.MemberContextApi;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Kiểm chứng provider actor hiện tại bằng fixture trong bộ nhớ.
 *
 * <p>Không đăng nhập JWT thật, không HTTP, database hay Keycloak. Actor chỉ
 * được tin sau khi JWT (subject, issuer, email đã xác minh) khớp và
 * MemberContextApi phân giải WorkingContext/ownership; request attribute do
 * client tự đặt không bao giờ là nguồn quyền.
 */
class AuthoritativeActorContextTest {

    private static final String ISSUER = "https://issuer.example.test/realms/posadvance";
    private static final String SUBJECT = "user-1";
    private static final String MEMBERSHIP_ID = "membership-1";
    private static final String MERCHANT_ID = "merchant-1";

    private final MemberContextApi memberContext = mock(MemberContextApi.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<ApprovedExecutionActorApi> executionActors =
            (ObjectProvider<ApprovedExecutionActorApi>) mock(ObjectProvider.class);

    private final CurrentActorContextProviderImpl provider =
            new CurrentActorContextProviderImpl(memberContext, executionActors, mock(ObjectProvider.class));
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @BeforeEach
    void setUp() {
        authenticateAs(SUBJECT);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        when(executionActors.getIfAvailable()).thenReturn(null);
        when(memberContext.initMemberContext()).thenReturn(verifiedActor());
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void resolvedActorPublishesVerifiedMembershipTypeAndIgnoresPresetAttribute() {
        // Giá trị client tự đặt phải bị ghi đè bằng loại membership đã xác minh.
        request.setAttribute(SecurityUtils.ATTR_CURRENT_MEMBERSHIP_TYPE, "MERCHANT_OWNER");
        request.setAttribute(CurrentActorContextProviderImpl.CURRENT_ACTOR_ATTRIBUTE, "not-an-actor");

        CurrentActorContext actual = provider.current();

        assertEquals("MERCHANT", actual.membershipScope());
        assertEquals("MERCHANT_STAFF", actual.membershipType());
        assertEquals("MERCHANT_STAFF",
                request.getAttribute(SecurityUtils.ATTR_CURRENT_MEMBERSHIP_TYPE));
    }

    @Test
    void secondCallInSameRequestUsesVerifiedCacheForSameAuthentication() {
        CurrentActorContext first = provider.current();
        CurrentActorContext second = provider.current();

        assertEquals(first, second);
        assertEquals("MERCHANT_STAFF",
                request.getAttribute(SecurityUtils.ATTR_CURRENT_MEMBERSHIP_TYPE));
        verify(memberContext, times(1)).initMemberContext();
    }

    @Test
    void cachedActorCannotSwitchAuthenticatedIdentity() {
        provider.current();
        authenticateAs("another-user");

        assertThrows(BusinessException.class, provider::current);
        assertNull(request.getAttribute(SecurityUtils.ATTR_CURRENT_MEMBERSHIP_TYPE));
    }

    @Test
    void selectorMembershipMismatchIsDeniedAndPublishesNothing() {
        request.addHeader("X-Membership-Id", "membership-of-another-tenant");
        request.setAttribute(SecurityUtils.ATTR_CURRENT_MEMBERSHIP_TYPE, "MERCHANT_OWNER");

        assertThrows(BusinessException.class, provider::current);
        assertNull(request.getAttribute(SecurityUtils.ATTR_CURRENT_MEMBERSHIP_TYPE));
    }

    /** Actor đã xác minh dùng chung cho các ca kiểm thử trong phạm vi Merchant. */
    private CurrentActorContext verifiedActor() {
        return new CurrentActorContext(
                "MERCHANT", SUBJECT, MEMBERSHIP_ID, MERCHANT_ID, "MERCHANT_STAFF",
                MembershipDomain.MERCHANT, null, null, null, 1L,
                "merchant-assignment-1", 1L, ISSUER, "ACTIVE", "binding-1", 1L);
    }

    /** Gắn JWT tổng hợp có email đã xác minh vào SecurityContext của ca kiểm thử. */
    private void authenticateAs(String subject) {
        Jwt jwt = Jwt.withTokenValue("synthetic-not-a-provider-token")
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(subject)
                .claim("email", "staff@example.test")
                .claim("email_verified", true)
                .issuedAt(Instant.parse("2026-12-12T00:00:00Z"))
                .expiresAt(Instant.parse("2026-12-12T01:00:00Z"))
                .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }
}
