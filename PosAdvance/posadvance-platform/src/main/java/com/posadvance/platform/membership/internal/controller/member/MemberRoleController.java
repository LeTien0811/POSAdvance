package com.posadvance.platform.membership.internal.controller.member;

import com.posadvance.platform.authorization.api.dto.audit.RoleAuditResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.api.dto.memberRole.MembershipRoleResponse;
import com.posadvance.platform.membership.api.dto.memberRole.ReplaceMembershipRolesRequest;
import com.posadvance.platform.membership.api.memberRole.MemberRoleQueryApi;
import com.posadvance.platform.membership.api.memberRole.MemberRoleWriteApi;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/membership-roles")
@RequiredArgsConstructor
public class MemberRoleController {
    private final MemberRoleQueryApi queries;
    private final MemberRoleWriteApi writes;
    private final CurrentActorContextProvider actors;

    public record CurrentRole(
            String roleId,
            String code,
            String name,
            String roleScope) {
    }

    @GetMapping
    public List<CurrentRole> currentRole() {
        List<BusinessRolesResponse> roles = queries.getRolesForActor(actors.current());
        return roles.stream().map(role -> new CurrentRole(role.getRoleId(), role.getCode(),
                role.getName(), role.getRoleScope())).toList();
    }

    @GetMapping("/staff/{membershipId}")
    @RequirePermission(action = "ROLE_DIRECTORY", resourceType = "ROLE")
    public List<MembershipRoleResponse> assignments(@PathVariable String membershipId) {
        return queries.assignments(membershipId);
    }

    @GetMapping("/staff/{membershipId}/history")
    public Page<RoleAuditResponse> history(@PathVariable String membershipId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.history(membershipId, PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100))));
    }

    @PutMapping("/staff/{membershipId}/roles")
    @RequirePermission(action = "ROLE_ASSIGNMENT", resourceType = "ROLE")
    public ResponseEntity<Void> replace(@PathVariable String membershipId,
            @Valid @RequestBody ReplaceMembershipRolesRequest request) {
        var actor = actors.current();
        writes.replaceStaffRoles(membershipId, actor.merchantId(), actor.membershipId(), request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/staff/{membershipId}/roles")
    @RequirePermission(action = "ROLE_ASSIGNMENT", resourceType = "ROLE")
    public ResponseEntity<Void> add(@PathVariable String membershipId,
            @Valid @RequestBody ReplaceMembershipRolesRequest request) {
        writes.addStaffRoles(membershipId, request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/staff/{membershipId}/roles/{roleId}")
    @RequirePermission(action = "ROLE_ASSIGNMENT", resourceType = "ROLE")
    public ResponseEntity<Void> revoke(@PathVariable String membershipId, @PathVariable String roleId) {
        writes.revoke(membershipId, roleId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/stores/{storeId}/members/{membershipId}/roles/{roleId}")
    @RequirePermission(action = "ROLE_ASSIGNMENT", resourceType = "ROLE", storeIdParam = "storeId")
    public ResponseEntity<Void> revokeStore(@PathVariable String storeId, @PathVariable String membershipId,
            @PathVariable String roleId) {
        writes.revokeStoreRole(storeId, membershipId, roleId);
        return ResponseEntity.noContent().build();
    }
}
