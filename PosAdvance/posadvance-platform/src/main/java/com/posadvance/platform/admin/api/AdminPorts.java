package com.posadvance.platform.admin.api;

import com.posadvance.platform.admin.api.AdminContracts.*;

import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/**
 * Contract port công khai của System Portal (admin.api): module khác
 * (authorization, merchant, reporting, policy) implement các port này mà
 * không import admin.internal. Không import repository/service internal
 * của module khác qua các port này.
 */
@NoArgsConstructor
public final class AdminPorts {

    public interface AuthorizationPort {
        void requireSystemPermission(String actorUserId, UUID systemMembershipId,
                String action, String resourceType, String resourceId);

        List<String> effectiveSystemPermissions(String actorUserId, UUID membershipId);

        void assignSystemRole(String actorUserId, UUID targetMembershipId, String roleCode, String reason);

        void revokeSystemRole(String actorUserId, UUID targetMembershipId, String roleCode, String reason);

        /**
         * Gán vai trò khởi tạo duy nhất trong quá trình System Bootstrap nguyên tử
         * (chỉ chấp nhận SYSTEM_ADMIN hoặc SYSTEM_AUDITOR). Không dùng cho API thường.
         */
        default void assignInitialBootstrapSystemRole(UUID targetMembershipId, String roleCode,
                String operatorSubject) {
            throw new UnsupportedOperationException("Bootstrap system role assignment is not configured");
        }

        /** Narrow legal review fallback; authority is active System roles and memberships, never caller hints. */
        default boolean isSoleActiveSystemAdmin(String actorUserId, UUID membershipId) {
            return false;
        }

        /**
         * Kiểm tra vai trò hệ thống chuẩn (roleScope=SYSTEM, ownerScope=SYSTEM, ACTIVE)
         * đã sẵn sàng.
         */
        default boolean hasActiveSystemRole(String roleCode) {
            return false;
        }
    }

    public interface MerchantPort {
        Page<MerchantView> searchAll(String keyword, int limit, int offset);

        MerchantView changeStatus(String merchantId, MerchantStatusChange change,
                String actorUserId, UUID actingSystemMembershipId);

        List<Context> availableMerchantContexts(String actorUserId);

        boolean isExistingMerchant(String merchantId);
    }

    public interface ReportingPort {
        PlatformOverview overview();
    }

    public interface PolicyPort {
        Page<SystemPolicyView> listSystemPolicies(int limit, int offset);

        SystemPolicyView createSystemPolicy(NewSystemPolicy request, String actorUserId);

        SystemPolicyView updateSystemDraft(UUID policyId, UUID versionId,
                UpdateSystemPolicyDraft request, String actorUserId);

        SystemPolicyView submitSystemVersion(UUID policyId, UUID versionId, String actorUserId);

        SystemPolicyView approveSystemVersion(UUID policyId, UUID versionId, String actorUserId);

        SystemPolicyView publishSystemVersion(UUID policyId, UUID versionId, String actorUserId);
    }

    public interface PlatformAuditPort {
        Page<AuditView> searchPlatformAudit(String eventType, int limit, int offset);
    }
}
