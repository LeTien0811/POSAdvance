package com.posadvance.platform.admin.internal.web;

import com.posadvance.platform.policy.api.PolicyPermission;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.internal.application.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/platform")
public class SystemPlatformController {
    private final SystemAccessGuard guard;
    private final PlatformAdminService service;
    private final LocalAdminAuditService localAudit;

    public SystemPlatformController(SystemAccessGuard guard, PlatformAdminService service,
            LocalAdminAuditService localAudit) {
        this.guard = guard;
        this.service = service;
        this.localAudit = localAudit;
    }

    private SystemAccessGuard.SystemActor require(String s, UUID m, String permission, String type, String target) {
        return guard.require(s, m, permission, type, target);
    }

    @GetMapping("/overview")
    public PlatformOverview overview(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m) {
        require(s, m, "PLATFORM_DASHBOARD_VIEW", "PLATFORM", null);
        return service.overview();
    }

    @GetMapping("/merchants")
    public Page<MerchantView> merchants(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = "30") int limit, @RequestParam(defaultValue = "0") int offset) {
        require(s, m, "MERCHANT_VIEW_ALL", "MERCHANT", null);
        pagination(limit, offset);
        return service.merchants(keyword, limit, offset);
    }

    @PatchMapping("/merchants/{id}/status")
    public MerchantView merchantStatus(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable String id,
            @RequestBody MerchantStatusChange req) {
        var actor = require(s, m, "MERCHANT_STATUS_MANAGE", "MERCHANT", id);
        return service.changeMerchantStatus(id, req, actor);
    }

    @GetMapping("/policies")
    public Page<SystemPolicyView> policies(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @RequestParam(defaultValue = "30") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        require(s, m, PolicyPermission.POLICY_MANAGE, "POLICY", null);
        pagination(limit, offset);
        return service.policies(limit, offset);
    }

    @PostMapping("/policies")
    public ResponseEntity<SystemPolicyView> createPolicy(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @RequestBody NewSystemPolicy req) {
        var actor = require(s, m, PolicyPermission.POLICY_MANAGE, "POLICY", null);
        return ResponseEntity.status(201).body(service.createPolicy(req, actor));
    }

    @PutMapping("/policies/{policyId}/versions/{versionId}/draft")
    public SystemPolicyView draft(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID policyId, @PathVariable UUID versionId,
            @RequestBody UpdateSystemPolicyDraft req) {
        var actor = require(s, m, PolicyPermission.POLICY_MANAGE, "POLICY", policyId.toString());
        return service.updatePolicyDraft(policyId, versionId, req, actor);
    }

    @PostMapping("/policies/{policyId}/versions/{versionId}/submit")
    public SystemPolicyView submit(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID policyId,
            @PathVariable UUID versionId) {
        var actor = require(s, m, PolicyPermission.POLICY_MANAGE, "POLICY", policyId.toString());
        return service.submit(policyId, versionId, actor);
    }

    @PostMapping("/policies/{policyId}/versions/{versionId}/approve")
    public SystemPolicyView approve(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID policyId,
            @PathVariable UUID versionId) {
        var actor = require(s, m, PolicyPermission.POLICY_APPROVE, "POLICY", policyId.toString());
        return service.approve(policyId, versionId, actor);
    }

    @PostMapping("/policies/{policyId}/versions/{versionId}/publish")
    public SystemPolicyView publish(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID policyId,
            @PathVariable UUID versionId) {
        var actor = require(s, m, "POLICY_PUBLISH", "POLICY", policyId.toString());
        return service.publish(policyId, versionId, actor);
    }

    /**
     * Permission đọc audit hệ thống: {@code SYSTEM_AUDIT_READ} là mã catalogue
     * View/Action công bố (SYSTEM_AUDIT/READ); {@code PLATFORM_AUDIT_VIEW} là
     * mã cũ của endpoint này, giữ làm alias để không cắt quyền đã cấp. Cả hai
     * đều phải là permission scope SYSTEM qua AuthorizationPort chính thức và
     * chỉ actor SYSTEM đã xác minh mới qua được guard.
     */
    private static final java.util.List<String> AUDIT_READ_PERMISSIONS =
            java.util.List.of("SYSTEM_AUDIT_READ", "PLATFORM_AUDIT_VIEW");

    /**
     * Audit toàn nền tảng qua {@code PlatformAuditPort}: chưa có adapter của
     * module sở hữu dữ liệu (authorization/policy/merchant outbox...) nên
     * hiện fail-closed 503, không đọc trực tiếp bảng module khác, không trả
     * dữ liệu giả.
     */
    @GetMapping("/audit")
    public Page<AuditView> audit(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @RequestParam(required = false) String eventType,
            @RequestParam(defaultValue = "30") int limit, @RequestParam(defaultValue = "0") int offset) {
        guard.requireAny(s, m, AUDIT_READ_PERMISSIONS, "AUDIT", null);
        pagination(limit, offset);
        return service.audits(eventType, limit, offset);
    }

    /**
     * Audit hệ thống do module admin sở hữu ({@code admin_audit_event}), lọc
     * theo eventType/targetType/targetId/actorMembershipId và khoảng thời
     * gian nửa mở [from, to) dạng ISO-8601 Instant; phân trang limit/offset
     * theo quy ước hiện hữu (limit 1..100, offset là bội của limit).
     */
    @GetMapping("/audit/local")
    public Page<AuditView> local(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) UUID actorMembershipId,
            @RequestParam(required = false) java.time.Instant from,
            @RequestParam(required = false) java.time.Instant to,
            @RequestParam(defaultValue = "30") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        guard.requireAny(s, m, AUDIT_READ_PERMISSIONS, "AUDIT", null);
        pagination(limit, offset);
        return localAudit.search(new LocalAdminAuditService.AuditFilter(
                eventType, targetType, targetId, actorMembershipId, from, to), limit, offset);
    }

    private static void pagination(int n, int o) {
        if (n < 1 || n > 100 || o < 0)
            throw ApiProblem.bad("limit must be 1..100 and offset >=0");
    }
}
