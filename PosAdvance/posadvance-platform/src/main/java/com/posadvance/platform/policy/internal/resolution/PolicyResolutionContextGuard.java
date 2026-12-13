package com.posadvance.platform.policy.internal.resolution;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.policy.api.dto.PolicyResolutionRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Resolution access is not permission to manage/publish/assign a Policy. */
@Component
@RequiredArgsConstructor
public class PolicyResolutionContextGuard {
    private final CurrentActorContextProvider actors;
    private final MerchantQueryApi merchants;
    private final AuthorizationApi authorization;

    public void verify(PolicyResolutionRequest request) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) denied(HttpStatus.UNAUTHORIZED);
        if (request == null || request.merchantId() == null || request.effectiveAt() == null
                || request.domainOperation() == null || request.domainOperation().isBlank()
                || request.resolutionMode() == null || request.ruleTypeCodes().isEmpty()
                || request.ruleTypeCodes().size() > 50 || request.ruleTypeCodes().stream().anyMatch(String::isBlank)
                || !request.ruleTypeCodes().containsAll(request.requiredRuleTypeCodes())
                || !request.ruleTypeCodes().containsAll(request.requiredSystemRuleTypeCodes())) {
            throw new BusinessException("INVALID_POLICY_CONTEXT", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        var actor = actors.current();
        if (actor == null || actor.membershipId() == null
                || !SecurityUtils.getCurrentMemberId().equals(actor.keycloakUserId())
                || !request.merchantId().toString().equals(actor.merchantId())
                || !("MERCHANT".equals(actor.membershipScope()) || "STORE".equals(actor.membershipScope()))) {
            denied(HttpStatus.FORBIDDEN);
        }
        var member = merchants.findCurrentMembership(actor.keycloakUserId(), actor.membershipId(), actor.merchantId())
                .filter(m -> "ACTIVE".equals(m.status()) && actor.keycloakUserId().equals(m.keycloakUserId())
                        && actor.merchantId().equals(m.merchantId()) && actor.membershipId().equals(m.membershipId()));
        if (member.isEmpty() || merchants.getMerchantSummary(actor.merchantId()).filter(m -> m.isActive()).isEmpty()) {
            denied(HttpStatus.FORBIDDEN);
        }
        if (request.storeId() == null) {
            if (!"MERCHANT".equals(actor.membershipScope())) denied(HttpStatus.FORBIDDEN);
        } else {
            String store = request.storeId().toString();
            if (!merchants.isStoreActive(actor.merchantId(), store)) denied(HttpStatus.FORBIDDEN);
            var decision = authorization.checkStoreAccess(actor.keycloakUserId(), store);
            if (decision == null || !decision.allowed()
                    || !actor.merchantId().equals(decision.merchantId())
                    || !actor.membershipId().equals(decision.membershipId())) denied(HttpStatus.FORBIDDEN);
        }
    }

    private void denied(HttpStatus status) {
        throw new BusinessException("INVALID_POLICY_CONTEXT: unauthorized scope", status);
    }
}
