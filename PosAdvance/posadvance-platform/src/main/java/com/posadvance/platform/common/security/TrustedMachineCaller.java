package com.posadvance.platform.common.security;

import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.*;
import org.springframework.http.HttpStatus;
import java.net.URL;
import java.util.Arrays;
import java.util.Collection;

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
        Object issuerClaim = token.getClaims().get("iss");
        Object scopeClaim = token.getClaims().get("scope");
        if (!matchesIssuer(issuerClaim, issuer) || !containsAudience(token.getClaims().get("aud"), audience)
                || !client.equals(token.getClaims().get("azp")) || !subject.equals(token.getClaims().get("sub"))
                || !(scopeClaim instanceof String scopes) || !Arrays.asList(scopes.split(" ")).contains(scope)) {
            throw denied(errorCode);
        }
    }

    private static boolean matchesIssuer(Object claim, String issuer) {
        return issuer.equals(claim) || (claim instanceof URL url && issuer.equals(url.toExternalForm()));
    }

    private static boolean containsAudience(Object claim, String audience) {
        if (claim instanceof String single) return audience.equals(single);
        return claim instanceof Collection<?> values
                && values.stream().allMatch(value -> value instanceof String text && !text.isBlank())
                && values.contains(audience);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static BusinessException denied(String code) {
        return new BusinessException(code, HttpStatus.FORBIDDEN);
    }
}
