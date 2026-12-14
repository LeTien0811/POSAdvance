package com.posadvance.platform.common.security;

import com.posadvance.platform.common.exception.BusinessException;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TrustedMachineCallerTest {
    private static final String ISSUER = "https://auth.example.test/realms/qa";
    private static final String AUDIENCE = "core-identity";
    private static final String CLIENT = "identity-source";
    private static final String SUBJECT = "service-identity";
    private static final String SCOPE = "identity.store.reconcile";

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    static Stream<Arguments> rejectedClaims() {
        return Stream.of(
                Arguments.of("aud", null),
                Arguments.of("aud", List.of("other")),
                Arguments.of("aud", List.of(AUDIENCE, 42)),
                Arguments.of("aud", Map.of("value", AUDIENCE)),
                Arguments.of("scope", null),
                Arguments.of("scope", List.of(SCOPE)),
                Arguments.of("scope", "profile"),
                Arguments.of("iss", "https://other.example.test/realms/qa"),
                Arguments.of("azp", "other-client"),
                Arguments.of("sub", "other-subject"));
    }

    @ParameterizedTest
    @MethodSource("rejectedClaims")
    void rejectsInvalidClaimWithForbidden(String name, Object value) {
        authenticate(name, value);
        var error = assertThrows(BusinessException.class, this::require);
        assertEquals(HttpStatus.FORBIDDEN, error.getStatus());
    }

    @Test
    void acceptsValidCallerWithAudienceArrayOrSingleValue() {
        authenticate("aud", List.of(AUDIENCE, "account"));
        assertDoesNotThrow(this::require);
        authenticate("aud", AUDIENCE);
        assertDoesNotThrow(this::require);
    }

    private void authenticate(String name, Object value) {
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer fixture");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        var jwt = Jwt.withTokenValue("fixture").header("alg", "RS256")
                .claim("iss", ISSUER).claim("aud", List.of(AUDIENCE)).claim("sub", SUBJECT)
                .claim("azp", CLIENT).claim("scope", "profile " + SCOPE)
                .claims(claims -> { if (value == null) claims.remove(name); else claims.put(name, value); })
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }

    private void require() {
        TrustedMachineCaller.require(ISSUER, AUDIENCE, CLIENT, SUBJECT, SCOPE, "MACHINE_REQUIRED");
    }
}
