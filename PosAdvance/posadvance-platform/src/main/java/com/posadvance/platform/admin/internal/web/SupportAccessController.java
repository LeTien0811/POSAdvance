package com.posadvance.platform.admin.internal.web;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.internal.application.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admin/platform/support-access")
public class SupportAccessController {
    private final SystemAccessGuard guard;
    private final SupportAccessService access;
    private final SupportPolicyService policy;

    public SupportAccessController(SystemAccessGuard guard, SupportAccessService access, SupportPolicyService policy) {
        this.guard = guard;
        this.access = access;
        this.policy = policy;
    }

    @PostMapping
    public ResponseEntity<SupportRequest> create(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @RequestBody CreateSupportRequest body) {
        var actor = guard.require(s, m, "SYSTEM_SUPPORT_ACCESS", "MERCHANT",
                body == null ? null : body.targetMerchantId());
        return ResponseEntity.status(201).body(access.request(body, actor, policy.maxMinutes()));
    }

    @GetMapping("/mine")
    public List<SupportRequest> mine(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m) {
        var actor = guard.require(s, m, "SYSTEM_SUPPORT_ACCESS", "SUPPORT_REQUEST", null);
        return access.mine(actor.keycloakUserId());
    }

    @PostMapping("/{id}/approve")
    public SupportRequest approve(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID id,
            @RequestBody SupportDecision input) {
        var actor = guard.require(s, m, "SYSTEM_SUPPORT_APPROVE", "SUPPORT_REQUEST", id.toString());
        return access.decide(id, true, input, actor);
    }

    @PostMapping("/{id}/deny")
    public SupportRequest deny(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID id,
            @RequestBody SupportDecision input) {
        var actor = guard.require(s, m, "SYSTEM_SUPPORT_APPROVE", "SUPPORT_REQUEST", id.toString());
        return access.decide(id, false, input, actor);
    }

    @PostMapping("/{id}/revoke")
    public SupportRequest revoke(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID id,
            @RequestBody SupportDecision input) {
        var actor = guard.require(s, m, "SYSTEM_SUPPORT_APPROVE", "SUPPORT_REQUEST", id.toString());
        return access.revoke(id, input, actor);
    }
}
