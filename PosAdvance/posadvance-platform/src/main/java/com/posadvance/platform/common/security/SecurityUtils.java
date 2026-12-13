package com.posadvance.platform.common.security;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.dto.JwtUserInfo;
import com.posadvance.platform.common.exception.BusinessException;

import lombok.extern.slf4j.Slf4j;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Slf4j
public class SecurityUtils {

    /** Request attribute name for the verified membership type (set by IAM provider). */
    public static final String ATTR_CURRENT_MEMBERSHIP_TYPE = "POSADVANCE_CURRENT_MEMBERSHIP_TYPE";

    /**
     * Request attribute under which a verified {@link CurrentActorContext} may be
     * cached by the IAM provider. The value is only trusted after subject/issuer
     * are re-checked against the authenticated JWT; it is never trusted alone.
     */
    public static final String ATTR_CURRENT_ACTOR_CONTEXT = "POSADVANCE_CURRENT_ACTOR_CONTEXT";

    /** Tên Keycloak Role hệ thống chính xác theo DEC-02/06/21 (phân biệt hoa thường). */
    public static final String SYSTEM_KEYCLOAK_ROLE = "System";

    /**
     * Lazily registered by {@link SecurityUtilsContextRegistrar}. The provider is
     * the authoritative source: it resolves the actor through MemberContextApi
     * (WorkingContext/ownership) instead of trusting selector headers.
     */
    private static volatile CurrentActorContextProvider actorContextProvider;

    static void registerActorContextProvider(CurrentActorContextProvider provider) {
        actorContextProvider = provider;
    }

    /** Test-only hook to clear the registered provider. */
    static void clearActorContextProviderForTest() {
        actorContextProvider = null;
    }

    /**
     * Verified actor for the current request/workflow. Fail-closed: throws
     * AUTHORITATIVE_ACTOR_REQUIRED when no verified context can be established.
     * Selector headers/params are never read here.
     */
    public static CurrentActorContext requireCurrentActor() {
        CurrentActorContextProvider provider = actorContextProvider;
        if (provider != null) {
            CurrentActorContext actor = provider.current();
            if (actor == null) {
                throw denied();
            }
            verifyActorMatchesJwtIfPresent(actor);
            return actor;
        }
        // No Spring provider (unit tests / non-web): only accept a cached actor
        // whose subject and issuer match the authenticated JWT exactly.
        Jwt jwt = requireAuthenticatedJwt();
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            Object cached = servlet.getRequest().getAttribute(ATTR_CURRENT_ACTOR_CONTEXT);
            if (cached instanceof CurrentActorContext actor
                    && jwt.getSubject().equals(actor.subject())
                    && actor.issuer() != null
                    && jwt.getIssuer() != null
                    && jwt.getIssuer().toString().equals(actor.issuer())) {
                return actor;
            }
        }
        throw denied();
    }

    private static void verifyActorMatchesJwtIfPresent(CurrentActorContext actor) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token && token.isAuthenticated()) {
            Jwt jwt = token.getToken();
            if (jwt.getSubject() == null || !jwt.getSubject().equals(actor.subject())) {
                throw denied();
            }
            if (actor.issuer() != null && jwt.getIssuer() != null
                    && !jwt.getIssuer().toString().equals(actor.issuer())) {
                throw denied();
            }
        }
        // No JWT: only reachable for approved workflow actors resolved and
        // re-verified by the provider; identity comes from stored evidence.
    }

    private static BusinessException denied() {
        return new BusinessException("AUTHORITATIVE_ACTOR_REQUIRED", HttpStatus.FORBIDDEN);
    }

    private static String requireNonBlank(String value) {
        if (value == null || value.isBlank()) {
            throw denied();
        }
        return value;
    }

    /** Verified Merchant of the current actor. Fail-closed when absent. */
    public static String getCurrentMerchantId() {
        return requireNonBlank(requireCurrentActor().merchantId());
    }

    /**
     * Verified Merchant of the current actor, or {@code null} when the verified
     * actor legitimately has no Merchant scope (e.g. Group/System scope).
     * Unauthenticated/unverified callers still fail closed with an exception;
     * {@code null} never means "skip tenant checks for anonymous callers".
     */
    public static String getCurrentMerchantIdOptional() {
        String merchantId = requireCurrentActor().merchantId();
        return merchantId == null || merchantId.isBlank() ? null : merchantId;
    }

    /** Verified membership id of the current actor. Fail-closed when absent. */
    public static String getCurrentMembershipId() {
        return requireNonBlank(requireCurrentActor().membershipId());
    }

    /**
     * Verified Store of the current actor, or {@code null} when the verified
     * actor has no Store scope. Callers must still authorize the target Store;
     * unauthenticated callers fail closed with an exception.
     */
    public static String getCurrentStoreId() {
        String storeId = requireCurrentActor().storeId();
        return storeId == null || storeId.isBlank() ? null : storeId;
    }

    /** Keycloak subject of the authenticated JWT. Fail-closed when absent. */
    public static String getCurrentKeycloakUserId() {
        return requireAuthenticatedJwt().getSubject();
    }

    /**
     * Historical alias used by call sites that compare against
     * {@code keycloakUserId} or pass it where a Keycloak user id is expected
     * (authorization checkPermission/checkStoreAccess). It is the JWT subject,
     * NOT the membership id; use {@link #getCurrentMembershipId()} for that.
     */
    public static String getCurrentMemberId() {
        return getCurrentKeycloakUserId();
    }

    /**
     * Kiểm tra JWT mang đúng Keycloak Role theo tên chính xác (realm_access
     * hoặc resource_access.*.roles). Không suy diễn từ authority đã chuẩn hóa
     * ROLE_* và không dùng claim này một mình để cấp quyền: DEC-02/06/21 yêu
     * cầu đồng thời SystemMembership ACTIVE, System Role/grant và resource scope.
     */
    public static boolean hasExactKeycloakRole(Jwt jwt, String exactRoleName) {
        if (jwt == null || exactRoleName == null) return false;
        if (rolesContain(jwt.getClaim("realm_access"), exactRoleName)) return true;
        Object resourceAccess = jwt.getClaim("resource_access");
        if (resourceAccess instanceof java.util.Map<?, ?> clients) {
            for (Object client : clients.values()) {
                if (rolesContain(client, exactRoleName)) return true;
            }
        }
        return false;
    }

    private static boolean rolesContain(Object claim, String exactRoleName) {
        if (claim instanceof java.util.Map<?, ?> map
                && map.get("roles") instanceof java.util.Collection<?> roles) {
            return roles.stream().anyMatch(exactRoleName::equals);
        }
        return false;
    }

    /**
     * isSystemAdmin chỉ là giá trị suy ra (derived only): actor đã xác minh
     * scope SYSTEM, loại SYSTEM_ADMIN và JWT mang đúng Keycloak Role "System".
     * Thiếu bất kỳ điều kiện nào (kể cả token cũ sau khi thu hồi membership,
     * khi provider không còn phân giải được actor SYSTEM) đều trả false.
     * Không phải bypass: caller vẫn phải kiểm tra permission/resource scope.
     */
    public static boolean isSystemAdmin() {
        try {
            CurrentActorContext actor = requireCurrentActor();
            return "SYSTEM".equals(actor.membershipScope())
                    && "SYSTEM_ADMIN".equals(actor.membershipType())
                    && hasExactKeycloakRole(requireAuthenticatedJwt(), SYSTEM_KEYCLOAK_ROLE);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /** True only for a verified Merchant/Business assignment owner. */
    public static boolean isMerchantOwner() {
        try {
            CurrentActorContext actor = requireCurrentActor();
            return actor.assignmentOwner()
                    && ("MERCHANT_OWNER".equals(actor.membershipType())
                            || "BUSINESS_OWNER".equals(actor.membershipType()));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public static String getCurrentBearerToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuth && jwtAuth.isAuthenticated()) {
            return jwtAuth.getToken().getTokenValue();
        }
        return null;
    }

    public static Jwt requireAuthenticatedJwt() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken token) ||
                !token.isAuthenticated()) {
            throw new BusinessException("AUTHENTICATED_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }

        Jwt jwt = token.getToken();
        if (jwt.getIssuer() == null || jwt.getSubject() == null
                || jwt.getSubject().isBlank()) {
            throw new BusinessException(
                    "AUTHENTICATED_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }

        return jwt;
    }

    public static JwtUserInfo getAuthenticationUserInfo() {
        Jwt jwt = requireAuthenticatedJwt();
        return new JwtUserInfo(
                jwt.getSubject(),
                jwt.getClaimAsString("given_name"),
                jwt.getClaimAsString("family_name"),
                jwt.getClaimAsString(
                        "name"),
                jwt.getClaimAsString(
                        "email"),
                getRolesCurrentUser());
    }

    public static List<String> getRolesCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getAuthorities() == null
                || authentication.getAuthorities().isEmpty()) {
            return Collections.emptyList();
        }
        return authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }

    public static void requireVerifiedEmail() {
        Jwt jwt = requireAuthenticatedJwt();
        Boolean emailVerified = jwt.getClaimAsBoolean("email_verified");
        String email = jwt.getClaimAsString("email");
        if (!Boolean.TRUE.equals(emailVerified) || email == null || email.isBlank()) {
            throw new BusinessException("EMAIL_NOT_VERIFIED", HttpStatus.FORBIDDEN);
        }
    }

    /** Suy ra từ actor đã xác minh; không dùng JWT realm role làm lối tắt cấp quyền. */
    public static boolean isOwner() {
        return isMerchantOwner();
    }

    public static boolean isStaff() {
        try {
            String type = requireCurrentActor().membershipType();
            return type != null && type.endsWith("_STAFF");
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public static boolean isAdmin() {
        return isSystemAdmin();
    }
}
