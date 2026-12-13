package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.api.AdminPorts.*;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import org.springframework.stereotype.Service;
import java.util.UUID;

/**
 * Pure orchestrator. Each other module owns validation, transaction and audit
 * of its own mutation.
 */
@Service
public class PlatformAdminService {
    private final ReportingPort reporting;
    private final MerchantPort merchant;
    private final PolicyPort policy;
    private final PlatformAuditPort platformAudit;

    public PlatformAdminService(ReportingPort reporting, MerchantPort merchant, PolicyPort policy,
            PlatformAuditPort platformAudit) {
        this.reporting = reporting;
        this.merchant = merchant;
        this.policy = policy;
        this.platformAudit = platformAudit;
    }

    public PlatformOverview overview() {
        return reporting.overview();
    }

    public Page<MerchantView> merchants(String keyword, int limit, int offset) {
        return merchant.searchAll(keyword, limit, offset);
    }

    public MerchantView changeMerchantStatus(String id, MerchantStatusChange input,
            SystemAccessGuard.SystemActor actor) {
        if (input == null || input.status() == null || input.status().isBlank() || input.reason() == null
                || input.reason().isBlank())
            throw ApiProblem.bad("Status and reason required");
        return merchant.changeStatus(id, input, actor.keycloakUserId(), actor.membershipId());
    }

    public Page<SystemPolicyView> policies(int n, int o) {
        return policy.listSystemPolicies(n, o);
    }

    public SystemPolicyView createPolicy(NewSystemPolicy input, SystemAccessGuard.SystemActor actor) {
        if (input == null)
            throw ApiProblem.bad("Policy request required");
        return policy.createSystemPolicy(input, actor.keycloakUserId());
    }

    public SystemPolicyView updatePolicyDraft(UUID policyId, UUID versionId, UpdateSystemPolicyDraft input,
            SystemAccessGuard.SystemActor actor) {
        if (input == null)
            throw ApiProblem.bad("Draft update request required");
        return policy.updateSystemDraft(policyId, versionId, input, actor.keycloakUserId());
    }

    public SystemPolicyView submit(UUID p, UUID v, SystemAccessGuard.SystemActor actor) {
        return policy.submitSystemVersion(p, v, actor.keycloakUserId());
    }

    public SystemPolicyView approve(UUID p, UUID v, SystemAccessGuard.SystemActor actor) {
        return policy.approveSystemVersion(p, v, actor.keycloakUserId());
    }

    public SystemPolicyView publish(UUID p, UUID v, SystemAccessGuard.SystemActor actor) {
        return policy.publishSystemVersion(p, v, actor.keycloakUserId());
    }

    public Page<AuditView> audits(String eventType, int n, int o) {
        return platformAudit.searchPlatformAudit(eventType, n, o);
    }
}
