package com.posadvance.platform.admin.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * DTO contracts for AdminManager. Reuse existing platform DTOs at integration
 * adapters if compatible.
 */
public final class AdminContracts {
    private AdminContracts() {
    }

    public record Page<T>(List<T> items, long total, int limit, int offset) {
    }

    public record Context(UUID membershipId, String membershipScope, String membershipType,
            String merchantId) {
    }

    public record AvailableContexts(String keycloakUserId, List<Context> contexts) {
    }

    public record CurrentContext(String keycloakUserId, Context context, List<String> effectivePermissions) {
    }

    public record SystemMembershipView(UUID id, String keycloakUserId, String membershipType,
            String status, long revision, Instant createdAt) {
    }

    public record CreateSystemMembership(String keycloakUserId, String membershipType) {
    }

    public record ChangeMembershipStatus(String status, long expectedRevision, String reason) {
    }

    public record RoleChange(String roleCode, String reason) {
    }

    public record MerchantView(String id, String name, String status) {
    }

    public record MerchantStatusChange(String status, String reason, Long expectedRevision) {
    }

    public record PlatformOverview(long totalMerchants, long activeMerchants,
            long activeStores, Instant calculatedAt) {
    }

    public record SettingView(String key, String type, String value, long revision) {
    }

    public record ChangeSetting(String value, long expectedRevision, String reason) {
    }

    public record AuditView(UUID id, String eventType, String actorId, String targetType,
            String targetId, String reason, Instant createdAt) {
    }

    public record PolicyParameter(String parameterKey, BigDecimal valueDecimal, Boolean valueBoolean,
            String valueText, String valueUnit) {
    }

    public record SystemPolicyView(UUID policyId, String policyCode, String ruleTypeCode,
            UUID versionId, int versionNo, String status) {
    }

    public record NewSystemPolicy(String policyCode, String ruleTypeCode, String description,
            boolean mandatory, int parameterSchemaVersion,
            String formulaCode, Integer formulaVersion,
            List<PolicyParameter> parameters) {
    }

    public record UpdateSystemPolicyDraft(long expectedRevision, String reason,
            List<PolicyParameter> parameters) {
    }

    public record SupportRequest(UUID id, String targetMerchantId, String action,
            String purpose, Instant expiresAt, String status,
            String requesterUserId, String reviewerUserId) {
    }

    public record CreateSupportRequest(String targetMerchantId, String action, String purpose,
            Instant expiresAt) {
    }

    public record SupportDecision(String reason) {
    }

    public record Error(String code, String message, Instant timestamp) {
    }
}
