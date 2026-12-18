package com.posadvance.platform.admin.internal.web;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.internal.application.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admin/platform/system-memberships")
public class SystemMembershipController {
    private final SystemAccessGuard guard;
    private final SystemMembershipService service;

    public SystemMembershipController(SystemAccessGuard guard, SystemMembershipService service) {
        this.guard = guard;
        this.service = service;
    }

    private SystemAccessGuard.SystemActor access(String scope, UUID id) {
        return guard.require(scope, id, "SYSTEM_ACCESS_MANAGE", "SYSTEM_MEMBERSHIP", null);
    }

    @GetMapping
    public List<SystemMembershipView> list(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m) {
        access(s, m);
        return service.all();
    }

    @PostMapping
    public ResponseEntity<SystemMembershipView> create(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @RequestBody CreateSystemMembership b) {
        return ResponseEntity.status(201).body(service.create(b, access(s, m)));
    }

    @PatchMapping("/{id}/status")
    public SystemMembershipView status(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID id,
            @RequestBody ChangeMembershipStatus b) {
        return service.changeStatus(id, b, access(s, m));
    }

    @PostMapping("/{id}/roles/assign")
    public ResponseEntity<Void> assignRole(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID id, @RequestBody RoleChange b) {
        service.assignRole(id, b, access(s, m));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/roles/revoke")
    public ResponseEntity<Void> revokeRole(@RequestHeader("X-Admin-Scope") String s,
            @RequestHeader("X-System-Membership-Id") UUID m, @PathVariable UUID id, @RequestBody RoleChange b) {
        service.revokeRole(id, b, access(s, m));
        return ResponseEntity.noContent().build();
    }
}
