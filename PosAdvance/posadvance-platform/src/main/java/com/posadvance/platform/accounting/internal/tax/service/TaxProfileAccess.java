package com.posadvance.platform.accounting.internal.tax.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class TaxProfileAccess {
    private final CurrentActorContextProvider actors;
    private final MerchantQueryApi merchants;
    private final AuthorizationApi authorization;

    public CurrentActorContext require(String permission) {
        var state = validatedActor();
        var actor = state.actor();
        var decision = authorization.checkPermission(actor.merchantId(), actor.keycloakUserId(), permission);
        if (decision == null || !decision.allowed())
            throw denied();
        return actor;
    }

    public record LocalAuthority(CurrentActorContext actor, String permission, String decisionId,
            Long membershipVersion, String reason) {
    }

    private record ActorState(CurrentActorContext actor, Long membershipVersion) {
    }

    public CurrentActorContext currentForLocalOperation() {
        return validatedActor().actor();
    }

    public LocalAuthority requireLocal(String permission) {
        var state = validatedActor();
        var actor = state.actor();
        var decision = authorization.checkPermissionForLocalTransaction(actor, permission);
        if (decision == null || !decision.allowed() || blank(decision.decisionId()) ||
                !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId()) ||
                !actor.membershipType().equals(decision.membershipType()) || state.membershipVersion() == null)
            throw denied();
        var after = validatedActor();
        if (!actor.equals(after.actor()) || !state.membershipVersion().equals(after.membershipVersion()))
            throw denied();
        return new LocalAuthority(actor, permission, decision.decisionId(), state.membershipVersion(),
                decision.reasonCode());
    }

    private ActorState validatedActor() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext()
                .getAuthentication();
        if (authentication == null || !authentication.isAuthenticated() ||
                authentication instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)
            throw new BusinessException("Authenticated membership required", HttpStatus.UNAUTHORIZED);
        var actor = actors.current();
        if (actor == null || blank(actor.merchantId()) || blank(actor.membershipId()) || blank(actor.keycloakUserId()))
            throw new BusinessException("Authenticated membership required", HttpStatus.UNAUTHORIZED);
        var membership = merchants.findCurrentMembership(actor.keycloakUserId(), actor.membershipId(), actor.merchantId())
                .filter(m -> "ACTIVE".equals(m.status()) && actor.merchantId().equals(m.merchantId()) &&
                        actor.keycloakUserId().equals(m.keycloakUserId()));
        if (merchants.getMerchantSummary(actor.merchantId()).filter(m -> m.isActive()).isEmpty())
            throw denied();
        if (membership.isEmpty()) {
            // Chủ Hệ Thống quản trị Chuỗi con theo WorkingContext thừa hưởng:
            // không có phân công trực tiếp tại Chuỗi. Chỉ chấp nhận khi Chuỗi
            // thuộc đúng Hệ Thống của actor; quyền xem/cấu hình vẫn do
            // AuthorizationApi kiểm tra ở require()/requireLocal().
            boolean groupActor = actor.membershipDomain() == MembershipDomain.GROUP
                    || "GROUP".equals(actor.membershipScope());
            boolean activeMember = actor.memberStatus() == null || "ACTIVE".equals(actor.memberStatus());
            if (!groupActor || !activeMember || blank(actor.groupId())
                    || !merchants.findGroupId(actor.merchantId()).filter(actor.groupId()::equals).isPresent())
                throw denied();
            return new ActorState(actor.withStore(null), actor.membershipVersion());
        }
        var direct = membership.get();
        if (actor.merchantAssignmentId() != null) {
            return new ActorState(actor.withStore(null), direct.membershipVersion());
        }
        return new ActorState(new CurrentActorContext(actor.membershipScope(), actor.keycloakUserId(),
                actor.membershipId(), actor.merchantId(),
                direct.membershipType()), direct.membershipVersion());
    }

    public void requireStore(CurrentActorContext actor, String storeId) {
        if (blank(storeId) || !merchants.isStoreActive(actor.merchantId(), storeId))
            throw denied();
        var decision = authorization.checkStoreAccess(actor.keycloakUserId(), storeId);
        if (decision == null || !decision.allowed())
            throw denied();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static BusinessException denied() {
        return new BusinessException("Tax access denied", HttpStatus.FORBIDDEN);
    }
}
