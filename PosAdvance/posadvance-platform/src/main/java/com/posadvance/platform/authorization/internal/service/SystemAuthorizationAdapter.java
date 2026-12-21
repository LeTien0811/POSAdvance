package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.admin.api.SystemMembershipQueryApi;
import com.posadvance.platform.admin.api.AdminPorts;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementation thật của cổng Authorization cho System Portal (DEC-02/06/21),
 * thay cho bean unavailable fail-closed trước đây.
 *
 * <p>
 * Điều kiện cấp quyền hệ thống, kiểm tra lại ở mọi command: SystemMembership
 * ACTIVE thuộc đúng subject, JWT mang đúng Keycloak Role "System", và
 * permission được cấp qua System Role (roleScope SYSTEM, ownerScope SYSTEM,
 * ACTIVE) liên kết với chính SystemMembership đó. Membership đã thu hồi làm
 * token cũ bị từ chối ngay vì truy vấn chỉ trả bản ghi ACTIVE. Không hợp nhất
 * quyền nghiệp vụ Merchant/Group/Store của cùng danh tính, trừ machine.* đã
 * gán tường minh cho System Role theo quyết định full AI cho SYSTEM_ADMIN.
 */
@Service
@RequiredArgsConstructor
public class SystemAuthorizationAdapter implements AdminPorts.AuthorizationPort {

    private final SystemMembershipQueryApi systemMemberships;
    private final SystemRoleAssignmentApi assignments;
    private final BusinessRoleRepository roles;
    private final PermissionRepository permissions;

    private static BusinessException denied() {
        return new BusinessException("SYSTEM_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
    }

    /** Xác minh lại SystemMembership ACTIVE + subject + Keycloak Role chính xác. */
    private void requireCanonicalSystemActor(String actorUserId, UUID systemMembershipId) {
        if (actorUserId == null || actorUserId.isBlank() || systemMembershipId == null) {
            throw denied();
        }
        var membership = systemMemberships.activeByMembershipId(systemMembershipId)
                .orElseThrow(SystemAuthorizationAdapter::denied);
        if (!actorUserId.equals(membership.keycloakUserId()) || !"ACTIVE".equals(membership.status())) {
            throw denied();
        }
        if (!SecurityUtils.hasExactKeycloakRole(
                SecurityUtils.requireAuthenticatedJwt(), SecurityUtils.SYSTEM_KEYCLOAK_ROLE)) {
            throw denied();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> effectiveSystemPermissions(String actorUserId, UUID membershipId) {
        requireCanonicalSystemActor(actorUserId, membershipId);
        List<String> roleIds = assignments.activeRoleIds(membershipId.toString());
        if (roleIds.isEmpty()) {
            return List.of();
        }
        // Chỉ Role scope SYSTEM do hệ thống sở hữu mới cấp quyền hệ thống;
        // Role nghiệp vụ initial SYSTEM-owned không được dùng tại đây.
        List<String> systemRoleIds = roles.findAllById(roleIds).stream()
                .filter(role -> "SYSTEM".equals(role.getRoleScope())
                        && "SYSTEM".equals(role.getOwnerScope())
                        && "ACTIVE".equals(role.getStatus()))
                .map(BusinessRoles::getRoleId)
                .toList();
        if (systemRoleIds.isEmpty()) {
            return List.of();
        }
        return permissions.findActiveSystemLinksForRoles(
                systemRoleIds, RoleStatus.ACTIVE, PermissionScope.SYSTEM).stream()
                .map(link -> link.getPermission().getCode())
                .distinct()
                .sorted()
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public void requireSystemPermission(String actorUserId, UUID systemMembershipId,
            String action, String resourceType, String resourceId) {
        if (action == null || action.isBlank()
                || !effectiveSystemPermissions(actorUserId, systemMembershipId).contains(action)) {
            throw denied();
        }
    }

    /** Role đích phải là System Role ACTIVE do hệ thống sở hữu. */
    private BusinessRoles requireSystemRole(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            throw denied();
        }
        BusinessRoles role = roles.findByCodeAndRoleScope(roleCode.trim(), "SYSTEM")
                .orElseThrow(SystemAuthorizationAdapter::denied);
        if (!"SYSTEM".equals(role.getOwnerScope()) || !"ACTIVE".equals(role.getStatus())) {
            throw denied();
        }
        return role;
    }

    /** Role cao nhất SYSTEM_ADMIN chỉ người đang giữ role này mới gán/thu hồi. */
    private void requireSystemAdminForProtectedRole(UUID actorMembershipId, BusinessRoles targetRole) {
        if (!"SYSTEM_ADMIN".equals(targetRole.getCode())) {
            return;
        }
        boolean holds = roles.findAllById(assignments.activeRoleIds(actorMembershipId.toString())).stream()
                .anyMatch(role -> "SYSTEM_ADMIN".equals(role.getCode()) && "ACTIVE".equals(role.getStatus()));
        if (!holds) {
            throw denied();
        }
    }

    private void requireRoleAdministration(String actorUserId, UUID actorMembershipId) {
        List<String> granted = effectiveSystemPermissions(actorUserId, actorMembershipId);
        if (!granted.contains("SYSTEM_ROLE_MANAGEMENT") && !granted.contains("ROLE_MANAGEMENT")) {
            throw denied();
        }
    }

    @Override
    @Transactional
    public void assignSystemRole(String actorUserId, UUID targetMembershipId, String roleCode, String reason) {
        // Actor quản trị được xác minh qua chính SystemMembership của actor
        // trong effectiveSystemPermissions; target phải đang ACTIVE.
        var actorMembership = systemMemberships.activeByKeycloakUserId(actorUserId)
                .orElseThrow(SystemAuthorizationAdapter::denied);
        requireRoleAdministration(actorUserId, actorMembership.id());
        systemMemberships.activeByMembershipId(targetMembershipId)
                .orElseThrow(SystemAuthorizationAdapter::denied);
        BusinessRoles role = requireSystemRole(roleCode);
        requireSystemAdminForProtectedRole(actorMembership.id(), role);
        assignments.assign(targetMembershipId.toString(), role.getRoleId(), actorUserId);
    }

    @Override
    @Transactional
    public void revokeSystemRole(String actorUserId, UUID targetMembershipId, String roleCode, String reason) {
        var actorMembership = systemMemberships.activeByKeycloakUserId(actorUserId)
                .orElseThrow(SystemAuthorizationAdapter::denied);
        requireRoleAdministration(actorUserId, actorMembership.id());
        BusinessRoles role = requireSystemRole(roleCode);
        requireSystemAdminForProtectedRole(actorMembership.id(), role);
        assignments.revoke(targetMembershipId.toString(), role.getRoleId(), actorUserId);
    }

    @Override
    @Transactional
    public void assignInitialBootstrapSystemRole(UUID targetMembershipId, String roleCode, String operatorSubject) {
        if (targetMembershipId == null || operatorSubject == null || operatorSubject.isBlank()
                || !java.util.Set.of("SYSTEM_ADMIN", "SYSTEM_AUDITOR").contains(roleCode)) {
            throw denied();
        }
        systemMemberships.activeByMembershipId(targetMembershipId)
                .orElseThrow(SystemAuthorizationAdapter::denied);
        BusinessRoles role = requireSystemRole(roleCode);
        assignments.assign(targetMembershipId.toString(), role.getRoleId(), operatorSubject.trim());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isSoleActiveSystemAdmin(String actorUserId, UUID membershipId) {
        requireCanonicalSystemActor(actorUserId, membershipId);
        var membership = systemMemberships.activeByMembershipId(membershipId).orElseThrow(
                SystemAuthorizationAdapter::denied);
        if (!"SYSTEM_ADMIN".equals(membership.membershipType())) {
            return false;
        }
        return roles.findByCodeAndRoleScope("SYSTEM_ADMIN", "SYSTEM")
                .filter(role -> "SYSTEM".equals(role.getOwnerScope()) && "ACTIVE".equals(role.getStatus()))
                .map(role -> assignments.listActiveAssignmentMemberIds(role.getRoleId()).stream()
                        .map(UUID::fromString)
                        .distinct()
                        .filter(id -> systemMemberships.activeByMembershipId(id).isPresent())
                        .toList())
                .filter(active -> active.size() == 1 && active.contains(membershipId))
                .isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveSystemRole(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            return false;
        }
        return roles.findByCodeAndRoleScope(roleCode.trim(), "SYSTEM")
                .filter(role -> "SYSTEM".equals(role.getOwnerScope()) && "ACTIVE".equals(role.getStatus()))
                .isPresent();
    }
}
