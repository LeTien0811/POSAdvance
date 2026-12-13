package com.posadvance.platform.policy.internal.application;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.policy.api.PolicyPermission;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.UUID;

/** Service-level guard, including direct Java callers. No client actor/tenant argument. */
@Component
@RequiredArgsConstructor
public class PolicyAssignmentAccess {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final MerchantQueryApi merchants;

    public CurrentActorContext requireManager() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new BusinessException("NOT_AUTHORIZED", HttpStatus.UNAUTHORIZED);
        }
        CurrentActorContext actor = actors.current();
        if (actor == null || actor.keycloakUserId() == null
                || !actor.keycloakUserId().equals(SecurityUtils.getCurrentMemberId())) {
            throw new BusinessException("NOT_AUTHORIZED", HttpStatus.UNAUTHORIZED);
        }
        if (actor.merchantId() == null || actor.membershipId() == null
                || !"MERCHANT".equals(actor.membershipScope())) {
            throw new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN);
        }
        var membership = merchants.findCurrentMembership(actor.keycloakUserId(), actor.membershipId(), actor.merchantId())
                .filter(m -> actor.keycloakUserId().equals(m.keycloakUserId())
                        && actor.merchantId().equals(m.merchantId())
                        && actor.membershipId().equals(m.membershipId())
                        && "ACTIVE".equals(m.status()))
                .orElseThrow(() -> new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN));
        if (merchants.getMerchantSummary(membership.merchantId()).filter(m -> m.isActive()).isEmpty()) {
            throw new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN);
        }
        // Existing public contract suppresses external authorization audit. Preview remains read-only;
        // successful writes persist their own mandatory audit in the local transaction.
        var scope = actor.merchantAssignmentId() == null ? actor : actor.withStore(null);
        var decision = authorization.checkPermissionForLocalTransaction(scope, PolicyPermission.POLICY_ASSIGN);
        if (decision == null || !decision.allowed()
                || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) {
            throw new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN);
        }
        uuid(actor.merchantId());
        uuid(actor.membershipId());
        return actor;
    }

    private UUID uuid(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN);
        }
    }
}
