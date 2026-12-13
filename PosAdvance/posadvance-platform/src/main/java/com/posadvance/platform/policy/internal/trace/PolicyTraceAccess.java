package com.posadvance.platform.policy.internal.trace;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.policy.api.enums.PolicyOwnerScope;
import com.posadvance.platform.policy.internal.persistence.entity.PolicyDefinition;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import java.util.UUID;

/** Uses established management permissions. No implicit SYSTEM/Owner/role-label allowance. */
@Component
@RequiredArgsConstructor
public class PolicyTraceAccess {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final MerchantQueryApi merchants;

    public CurrentActorContext requirePolicy(PolicyDefinition policy, String permission) {
        var actor = authenticated();
        if (policy.getOwnerScope() == PolicyOwnerScope.SYSTEM) {
            if (!"SYSTEM".equals(actor.membershipScope())) denied();
            // Existing local authorization builds a MERCHANT resource. An ALLOW there
            // cannot establish permission on a SYSTEM Policy; no role-label shortcut.
            throw new BusinessException("SYSTEM_POLICY_AUDIT_AUTHORIZATION_UNAVAILABLE", HttpStatus.FORBIDDEN);
        } else {
            if (policy.getOwnerScope() != PolicyOwnerScope.MERCHANT || policy.getOwnerId() == null
                    || !policy.getOwnerId().toString().equals(actor.merchantId())) denied();
            requireMerchant(actor, permission);
        }
        return actor;
    }

    public CurrentActorContext requireMerchant(String permission) {
        var actor = authenticated();
        requireMerchant(actor, permission);
        return actor;
    }

    public void requireStore(CurrentActorContext actor, UUID storeId) {
        if (storeId == null) return;
        var decision = authorization.checkStoreAccess(actor.keycloakUserId(), storeId.toString());
        if (!merchants.isStoreActive(actor.merchantId(), storeId.toString()) || decision == null || !decision.allowed()
                || !actor.merchantId().equals(decision.merchantId()) || !actor.membershipId().equals(decision.membershipId())) denied();
    }

    public void requireStoreOwnership(CurrentActorContext actor, UUID storeId) {
        if (storeId != null && merchants.findStoreById(storeId.toString())
                .filter(s -> actor.merchantId().equals(s.merchantId())).isEmpty()) denied();
    }

    private CurrentActorContext authenticated() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            throw new BusinessException("NOT_AUTHORIZED", HttpStatus.UNAUTHORIZED);
        }
        var actor = actors.current();
        if (actor == null || !SecurityUtils.getCurrentMemberId().equals(actor.keycloakUserId())) denied();
        return actor;
    }

    private void requireMerchant(CurrentActorContext actor, String permission) {
        if (!"MERCHANT".equals(actor.membershipScope()) || actor.merchantId() == null || actor.membershipId() == null) denied();
        var member = merchants.findCurrentMembership(actor.keycloakUserId(), actor.membershipId(), actor.merchantId())
                .filter(m -> "ACTIVE".equals(m.status()) && actor.keycloakUserId().equals(m.keycloakUserId())
                        && actor.merchantId().equals(m.merchantId()) && actor.membershipId().equals(m.membershipId()));
        if (member.isEmpty() || merchants.getMerchantSummary(actor.merchantId()).filter(m -> m.isActive()).isEmpty()) denied();
        requireDecision(actor.merchantAssignmentId() == null ? actor : actor.withStore(null), permission);
    }

    private void requireDecision(CurrentActorContext actor, String permission) {
        var decision = authorization.checkPermissionForLocalTransaction(actor, permission);
        if (decision == null || !decision.allowed() || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) denied();
    }

    private void denied() { throw new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN); }
}
