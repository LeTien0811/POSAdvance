package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.api.SystemMembershipQueryApi;
import com.posadvance.platform.admin.api.AdminPorts.*;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import org.springframework.stereotype.Service;
import java.util.*;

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

    public AvailableContexts available() {
        String user = identity.userId();
        List<Context> results = new ArrayList<>();
        memberships.activeByKeycloakUserId(user)
                .ifPresent(x -> results.add(new Context(x.id(), "SYSTEM", x.membershipType(), null)));
        // Must use Merchant public API, never merchant membership repository.
        results.addAll(merchant.availableMerchantContexts(user));
        return new AvailableContexts(user, List.copyOf(results));
    }

    public Context validateSelectedSystem(String scope, UUID id) {
        guard.requireActor(scope, id);
        var e = memberships.activeByMembershipId(id).orElseThrow(ApiProblem::denied);
        return new Context(e.id(), "SYSTEM", e.membershipType(), null);
    }
}
