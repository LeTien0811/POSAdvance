package com.posadvance.platform.iam.internal;

import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;

import org.springframework.stereotype.Component;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.keycloak.admin.client.Keycloak;
import jakarta.ws.rs.NotFoundException;
import java.util.Locale;

@Component
public class InvitationIdentityProviderImpl implements InvitationIdentityProvider {
    private final Keycloak keycloak;
    private final String realm;

    public InvitationIdentityProviderImpl(Keycloak keycloak, @Value("${keycloak.realm}") String realm) {
        this.keycloak = keycloak;
        this.realm = realm;
    }

    public AuthenticatedIdentity currentVerified() {
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();
        
        String email = jwt.getClaimAsString("email");
        if (jwt.getSubject() == null || email == null || email.isBlank()
                || !Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"))) {
            
            throw new BusinessException("EMAIL_VERIFICATION_REQUIRED", HttpStatus.FORBIDDEN);
        }

        try {
            var account = keycloak.realm(realm).users().get(jwt.getSubject()).toRepresentation();
            if (account == null || !jwt.getSubject().equals(account.getId())
                    || !Boolean.TRUE.equals(account.isEnabled())) {
                throw new BusinessException("AUTHENTICATED_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
            }
            if (!Boolean.TRUE.equals(account.isEmailVerified()) || account.getEmail() == null
                    || account.getEmail().isBlank()) {
                throw new BusinessException("EMAIL_VERIFICATION_REQUIRED", HttpStatus.FORBIDDEN);
            }
            String liveEmail = account.getEmail().trim();
            if (!liveEmail.equalsIgnoreCase(email.trim())) {
                throw new BusinessException("IDENTITY_EMAIL_CHANGED", HttpStatus.FORBIDDEN);
            }
            return new AuthenticatedIdentity(jwt.getSubject(), liveEmail.toLowerCase(Locale.ROOT), true);
        } catch (BusinessException ex) {
            throw ex;
        } catch (NotFoundException ex) {
            throw new BusinessException("AUTHENTICATED_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        } catch (RuntimeException ex) {
            throw new BusinessException("IDENTITY_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }
}
