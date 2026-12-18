package com.posadvance.platform.membership.internal.service.member;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.api.MemberOnboardingApi;
import com.posadvance.platform.membership.internal.accountstatus.SuspensionExpiryService;
import com.posadvance.platform.membership.internal.repository.membership.MembershipIdentityJdbcRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;

import java.util.List;

import org.keycloak.admin.client.Keycloak;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
class MemberWriteApiImpl implements MemberWriteApi {
    private final MembershipIdentityJdbcRepository memberships;
    private final Keycloak keycloak;
    private final MemberOnboardingApi onboarding;
    private final NativeIdentityFenceApi identities;
    private final SuspensionExpiryService suspensionExpiry;

    @Value("${keycloak.realm}")
    private String realm;

    @Override
    public String resolveVerifiedIdentity(String subject) {
        return resolveVerifiedIdentity(subject, false);
    }

    @Override
    public String resolveVerifiedOwnerIdentity(String subject) {
        onboarding.requireSetupEligible();
        return resolveVerifiedIdentity(subject, true);
    }

    private String resolveVerifiedIdentity(String subject, boolean allowInactiveOwner) {
        Jwt jwt = SecurityUtils.requireAuthenticatedJwt();
        if (subject == null || subject.isBlank() || !subject.equals(jwt.getSubject())) {
            throw new BusinessException("OWNER_IDENTITY_REQUIRED", HttpStatus.FORBIDDEN);
        }

        SecurityUtils.requireVerifiedEmail();

        String email = jwt.getClaimAsString("email");
        if (email == null || email.isBlank()) {
            throw new BusinessException("USER_CONTEXT_IS_WRONG", HttpStatus.BAD_REQUEST);
        }
        String fullName = jwt.getClaimAsString("name");
        String firstName = jwt.getClaimAsString("firstName");
        String lastName = jwt.getClaimAsString("lastName");

        if (fullName == null || fullName.isBlank()) {
            throw new BusinessException("REQUEST NOT FOUND", HttpStatus.BAD_REQUEST);
        }

        String normalizedName = fullName.strip();
        int lastSpace = normalizedName.lastIndexOf(' ');
        if (firstName == null || firstName.isBlank()) {
            firstName = normalizedName.substring(lastSpace + 1);
        }
        if (lastName == null || lastName.isBlank()) {
            lastName = lastSpace < 0 ? "" : normalizedName.substring(0, lastSpace).strip();
        }

        String verifiedFirstName = firstName;
        String verifiedLastName = lastName;
        return identities.withinUsers(
                List.of(subject),
                () -> {
                    // Đình chỉ đã hết hạn thì mở lại trước khi resolve; còn
                    // hạn/khóa admin sẽ bị upsert chặn với mã lỗi riêng.
                    suspensionExpiry.expireSuspensionIfNeededBySubject(subject);
                    return memberships.upsertVerifiedIdentity(
                            subject,
                            verifiedFirstName,
                            verifiedLastName,
                            fullName,
                            email,
                            allowInactiveOwner,
                            jwt.getIssuedAt());
                });
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void emailVerification() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken token) || !token.isAuthenticated()
                || token.getToken().getSubject() == null || token.getToken().getSubject().isBlank()) {
            throw new BusinessException("VERIFIED_MEMBERSHIP_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }

        String subject = token.getToken().getSubject();
        try {
            var user = keycloak.realm(realm).users().get(subject);
            var account = user.toRepresentation();
            if (!subject.equals(account.getId()) || !Boolean.TRUE.equals(account.isEnabled())) {
                throw new BusinessException("USER_IS_NOT_ACCEPTED", HttpStatus.FORBIDDEN);
            }
            if (Boolean.TRUE.equals(account.isEmailVerified())) {
                throw new BusinessException("EMAIL_ALREADY_VERIFIED", HttpStatus.CONFLICT);
            }
            if (account.getEmail() == null || account.getEmail().isBlank()) {
                throw new BusinessException("EMAIL_REQUIRED", HttpStatus.FORBIDDEN);
            }
            user.sendVerifyEmail();
        } catch (BusinessException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw new BusinessException("CANNOT_SEND_VERIFIED", HttpStatus.BAD_GATEWAY);
        }
    }

}
