package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.api.AdminPorts.*;
import com.posadvance.platform.admin.api.SystemMembershipQueryApi;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import com.posadvance.platform.common.security.SecurityUtils;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class AdminContextService {
    private final ActorIdentity identity;
    private final SystemMembershipQueryApi memberships;
    private final MerchantPort merchant;
    private final AuthorizationPort authorization;
    private final SystemAccessGuard guard;

    public AdminContextService(ActorIdentity identity, SystemMembershipQueryApi memberships,
            MerchantPort merchant, AuthorizationPort authorization, SystemAccessGuard guard) {
        this.identity = identity;
        this.memberships = memberships;
        this.merchant = merchant;
        this.authorization = authorization;
        this.guard = guard;
    }

    public CurrentContext current(String scope, UUID membershipId) {
        var actor = guard.requireActor(scope, membershipId);
        var e = memberships.activeByMembershipId(membershipId).orElseThrow(ApiProblem::denied);
        return new CurrentContext(actor.keycloakUserId(), new Context(e.id(), "SYSTEM", e.membershipType(), null),
                authorization.effectiveSystemPermissions(actor.keycloakUserId(), actor.membershipId()));
    }

    /**
     * Chỉ actor đã xác thực mang đúng Keycloak role "System" và có SystemMembership ACTIVE
     * mới được đọc /api/v1/admin/available-contexts; Business User hoặc tài khoản không đủ điều kiện
     * bị từ chối 403 FORBIDDEN (không rơi sang 503 của MerchantPort stub).
     */
    public AvailableContexts available() {
        String user = identity.userId();
        var jwt = SecurityUtils.requireAuthenticatedJwt();
        if (!SecurityUtils.hasExactKeycloakRole(jwt, SecurityUtils.SYSTEM_KEYCLOAK_ROLE)) {
            throw ApiProblem.denied();
        }
        var systemMembership = memberships.activeByKeycloakUserId(user).orElseThrow(ApiProblem::denied);

        List<Context> results = new ArrayList<>();
        results.add(new Context(systemMembership.id(), "SYSTEM", systemMembership.membershipType(), null));
        try {
            // Chỉ gắn thêm Merchant contexts nếu adapter MerchantPort thực tế được cấu hình.
            results.addAll(merchant.availableMerchantContexts(user));
        } catch (ApiProblem ex) {
            if (ex.status() != HttpStatus.SERVICE_UNAVAILABLE) {
                throw ex;
            }
        }
        return new AvailableContexts(user, List.copyOf(results));
    }

    public Context validateSelectedSystem(String scope, UUID id) {
        guard.requireActor(scope, id);
        var e = memberships.activeByMembershipId(id).orElseThrow(ApiProblem::denied);
        return new Context(e.id(), "SYSTEM", e.membershipType(), null);
    }
}
