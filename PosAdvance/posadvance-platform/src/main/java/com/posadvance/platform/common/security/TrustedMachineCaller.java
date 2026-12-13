package com.posadvance.platform.common.security;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.*;
import org.springframework.http.HttpStatus;
import java.util.Arrays;

/**
 * Checks an already signature-validated Resource Server principal; never
 * validates a raw token itself.
 */
public final class TrustedMachineCaller {
    private TrustedMachineCaller() {
    }

    public static void require(String issuer, String audience, String client, String subject, String scope,
            String errorCode) {
        var attrs = RequestContextHolder.getRequestAttributes();
        String header = attrs instanceof ServletRequestAttributes a ? a.getRequest().getHeader("Authorization") : null;
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (blank(issuer) || blank(audience) || blank(client) || blank(subject) || blank(scope) || header == null
                || !header.startsWith("Bearer ") || !(authentication instanceof JwtAuthenticationToken jwt)
                || !jwt.isAuthenticated())
            throw denied(errorCode);
        var token = jwt.getToken();
        String scopes = token.getClaimAsString("scope");
        if (!issuer.equals(token.getClaimAsString("iss")) || !token.getAudience().contains(audience)
                || !client.equals(token.getClaimAsString("azp")) || !subject.equals(token.getSubject())
                || scopes == null || !Arrays.asList(scopes.split(" ")).contains(scope))
            throw denied(errorCode);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static BusinessException denied(String code) {
        return new BusinessException(code, HttpStatus.FORBIDDEN);
    }
}
