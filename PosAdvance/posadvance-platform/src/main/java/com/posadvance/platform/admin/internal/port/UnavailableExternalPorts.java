package com.posadvance.platform.admin.internal.port;
import com.posadvance.platform.admin.api.AdminPorts;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.internal.web.ApiProblem;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.List;
import java.util.UUID;

/**
 * Fail closed until actual existing PosAdvance module API adapters are
 * injected.
 */
@Configuration
public class UnavailableExternalPorts {
    private static ApiProblem missing(String name) {
        return ApiProblem.unavailable(name + " integration adapter is not configured");
    }

    @Bean
    @ConditionalOnMissingBean(AdminPorts.AuthorizationPort.class)
    AdminPorts.AuthorizationPort unavailableAuthorization() {
        return new AdminPorts.AuthorizationPort() {
            public void requireSystemPermission(String a, UUID m, String p, String t, String r) {
                throw missing("Authorization");
            }

            public List<String> effectiveSystemPermissions(String a, UUID m) {
                throw missing("Authorization");
            }

            public void assignSystemRole(String a, UUID m, String r, String reason) {
                throw missing("Authorization");
            }

            public void revokeSystemRole(String a, UUID m, String r, String reason) {
                throw missing("Authorization");
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(AdminPorts.MerchantPort.class)
    AdminPorts.MerchantPort unavailableMerchant() {
        return new AdminPorts.MerchantPort() {
            public Page<MerchantView> searchAll(String q, int n, int o) {
                throw missing("Merchant");
            }

            public MerchantView changeStatus(String id, MerchantStatusChange ch, String u, UUID m) {
                throw missing("Merchant");
            }

            public List<Context> availableMerchantContexts(String id) {
                throw missing("Merchant");
            }

            public boolean isExistingMerchant(String id) {
                throw missing("Merchant");
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(AdminPorts.ReportingPort.class)
    AdminPorts.ReportingPort unavailableReporting() {
        return () -> {
            throw missing("Reporting");
        };
    }

    @Bean
    @ConditionalOnMissingBean(AdminPorts.PolicyPort.class)
    AdminPorts.PolicyPort unavailablePolicy() {
        return new AdminPorts.PolicyPort() {
            public Page<SystemPolicyView> listSystemPolicies(int n, int o) {
                throw missing("Policy");
            }

            public SystemPolicyView createSystemPolicy(NewSystemPolicy r, String a) {
                throw missing("Policy");
            }

            public SystemPolicyView updateSystemDraft(UUID p, UUID v, UpdateSystemPolicyDraft r, String a) {
                throw missing("Policy");
            }

            public SystemPolicyView submitSystemVersion(UUID p, UUID v, String a) {
                throw missing("Policy");
            }

            public SystemPolicyView approveSystemVersion(UUID p, UUID v, String a) {
                throw missing("Policy");
            }

            public SystemPolicyView publishSystemVersion(UUID p, UUID v, String a) {
                throw missing("Policy");
            }
        };
    }

    @Bean
    @ConditionalOnMissingBean(AdminPorts.PlatformAuditPort.class)
    AdminPorts.PlatformAuditPort unavailableAudit() {
        return (e, n, o) -> {
            throw missing("Audit");
        };
    }
}
