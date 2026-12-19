package com.posadvance.platform.authorization.internal.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.audit.RoleAuditResponse;
import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.dto.role.RoleSummaryDto;
import com.posadvance.platform.authorization.api.dto.role.InvitationRoleSnapshot;
import com.posadvance.platform.authorization.api.dto.role.HistoricalRoleSummary;
import com.posadvance.platform.authorization.api.permission.PermissionScope;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.entity.RoleChangeAudit;
import com.posadvance.platform.authorization.internal.entity.RolePermissionsAssignment;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.audit.RoleAuditRepository;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.authorization.internal.repository.role.MerchantRoleAssignmentRepository;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.RoleScope;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.beans.factory.annotation.Value;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BusinessRoleQueryApiImpl implements BusinessRoleQueryApi {
    private final BusinessRoleRepository roles;
    private final PermissionRepository permissions;
    private final RoleAuditRepository audits;
    private final CurrentActorContextProvider actors;
    private final MemberContextApi memberContext;
    private final MemberQueryApi members;
    private final AuthorizationApi authorization;
    private final MerchantRoleAssignmentRepository merchantRoles;
    private final RbacPolicy policy;
    private final EntityManager entityManager;
    private final OrganizationBranchApi branches;

    private String groupForMerchant(String merchantId) {
        return branches.findActiveMerchantBranch(merchantId).orElseThrow(this::denied).groupId();
    }

    private String groupForActor(CurrentActorContext actor) {
        return "GROUP".equals(actor.membershipScope()) ? actor.groupId() : groupForMerchant(actor.merchantId());
    }

    @Value("${app.authorization.group-owner-role-code:}")
    private String groupOwnerRoleCode;

    private List<String> roleScopes(CurrentActorContext actor) {
        if ("GROUP".equals(actor.membershipScope()))
            return List.of("GROUP", "MERCHANT", "STORE");
        if ("BUSINESS".equals(actor.membershipScope())) {
            return List.of("BUSINESS", "MERCHANT", "STORE");
        }
        if ("MERCHANT".equals(actor.membershipScope())) {
            return List.of("MERCHANT", "STORE");
        }
        if ("STORE".equals(actor.membershipScope())) {
            return List.of("STORE");
        }
        throw denied();
    }

    private List<PermissionScope> permissionScopes(CurrentActorContext actor) {
        if ("GROUP".equals(actor.membershipScope()))
            return List.of(PermissionScope.GROUP, PermissionScope.BUSINESS, PermissionScope.MERCHANT, PermissionScope.STORE);
        if ("BUSINESS".equals(actor.membershipScope())) {
            return List.of(PermissionScope.BUSINESS, PermissionScope.MERCHANT, PermissionScope.STORE);
        }
        if ("MERCHANT".equals(actor.membershipScope())) {
            return List.of(PermissionScope.BUSINESS, PermissionScope.MERCHANT, PermissionScope.STORE);
        }
        if ("STORE".equals(actor.membershipScope())) {
            return List.of(PermissionScope.BUSINESS, PermissionScope.STORE);
        }
        throw denied();
    }

    private BusinessException denied() {
        return new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private CurrentActorContext currentActor() {
        CurrentActorContext actor = actors.current();
        // Actor SYSTEM không có Merchant/Group context: chỉ cần membershipId,
        // phạm vi SYSTEM được kiểm tra riêng ở từng use case catalogue.
        if (actor == null || actor.membershipId() == null
                || (!"SYSTEM".equals(actor.membershipScope())
                        && (actor.merchantId() == null || actor.merchantId().isBlank())
                        && (actor.groupId() == null || actor.groupId().isBlank()))) {
            throw denied();
        }
        return actor;
    }

    private boolean isProtectedRoleCode(String code) {
        if (code == null || code.isBlank()) {
            return true;
        }
        if (groupOwnerRoleCode != null && !groupOwnerRoleCode.isBlank()
                && code.trim().equalsIgnoreCase(groupOwnerRoleCode.trim()))
            return true;
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        while (normalized.startsWith("ROLE_") || normalized.startsWith("V2_")) {
            if (normalized.startsWith("ROLE_")) {
                normalized = normalized.substring(5);
            } else {
                normalized = normalized.substring(3);
            }
        }
        return "OWNER".equals(normalized) || "MERCHANT_OWNER".equals(normalized)
                || "GROUP_OWNER".equals(normalized) || "BUSINESS_OWNER".equals(normalized)
                || "SYSTEM_ADMIN".equals(normalized) || "PLATFORM_ADMIN".equals(normalized)
                || "SUPER_ADMIN".equals(normalized) || "SUPERADMIN".equals(normalized)
                || "ADMIN".equals(normalized);
    }

    @Override
    public boolean isUsableForNativeStore(String roleId, String merchantId) {
        if (roleId == null || merchantId == null)
            return false;
        BusinessRoles role = roles.findActiveForMerchant(roleId, merchantId, groupForMerchant(merchantId)).orElse(null);
        if (role == null || !"STORE".equals(role.getRoleScope()) || isProtectedRoleCode(role.getCode()))
            return false;
        for (RolePermissionsAssignment link : permissions.findLinksForRole(roleId)) {
            Permissions permission = link.getPermission();
            if (link.isActive() && permission != null && permission.getStatus() == RoleStatus.ACTIVE
                    && permission.getPermissionScope() == PermissionScope.STORE)
                return true;
        }
        return false;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockRoleForScheduledActivation(String roleId, String scope, String merchantId, String groupId) {
        BusinessRoles role = roles.lockById(roleId).orElseThrow(this::denied);
        entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(role.getStatus()) || isProtectedRoleCode(role.getCode())
                || !policy.validRoleOwner(role.isInitialRole(), role.getOwnerScope(), role.getOwnerId(), merchantId,
                        groupId)) {
            throw denied();
        }
        MembershipScope membershipScope = MembershipScope.valueOf(scope);
        RoleScope roleScope = RoleScope.valueOf(role.getRoleScope());
        if (!scopeContains(membershipScope, roleScope))
            throw denied();
        List<String> permissionIds = permissions.findLinksForRole(roleId).stream()
                .map(RolePermissionsAssignment::getPermissionId).distinct().sorted().toList();
        List<RolePermissionsAssignment> links = new ArrayList<>();
        for (String permissionId : permissionIds) {
            var link = permissions.lockRolePermission(roleId, permissionId).orElseThrow(this::denied);
            entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
            links.add(link);
        }
        boolean usable = false;
        for (var link : links) {
            var permission = permissions.lockById(link.getPermissionId()).orElseThrow(this::denied);
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            if (link.isActive() && permission.getStatus() == RoleStatus.ACTIVE
                    && policy.isPermissionScopeAllowed(membershipScope, roleScope, permission.getPermissionScope())) {
                usable = true;
            }
        }
        if (!usable)
            throw denied();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String lockSystemMerchantOwnerRole() {
        BusinessRoles role = roles.lockSystemMerchantOwnerRole()
                .orElseThrow(() -> new BusinessException("MERCHANT_OWNER_ROLE_NOT_CONFIGURED", HttpStatus.CONFLICT));
        entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
        if (!"V2_MERCHANT_OWNER".equals(role.getCode()) || !"ACTIVE".equals(role.getStatus())
                || !role.isInitialRole() || !"MERCHANT".equals(role.getRoleScope())
                || !"SYSTEM".equals(role.getOwnerScope()) || role.getOwnerId() != null) {
            throw new BusinessException("MERCHANT_OWNER_ROLE_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }
        List<RolePermissionsAssignment> lockedLinks = new ArrayList<>();
        for (RolePermissionsAssignment link : permissions.findLinksForRole(role.getRoleId())) {
            var lockedLink = permissions.lockRolePermission(role.getRoleId(), link.getPermissionId())
                    .orElseThrow(this::denied);
            entityManager.refresh(lockedLink, LockModeType.PESSIMISTIC_WRITE);
            lockedLinks.add(lockedLink);
        }
        boolean hasPermission = false;
        for (RolePermissionsAssignment link : lockedLinks) {
            var permission = permissions.lockById(link.getPermissionId()).orElseThrow(this::denied);
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            if (link.isActive() && permission.getStatus() == RoleStatus.ACTIVE
                    && (permission.getPermissionScope() == PermissionScope.MERCHANT
                            || permission.getPermissionScope() == PermissionScope.STORE)) {
                hasPermission = true;
            }
        }
        if (!hasPermission) {
            throw new BusinessException("MERCHANT_OWNER_PERMISSION_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }
        return role.getRoleId();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String lockSystemGroupOwnerRole() {
        return lockSystemGroupOwnerRole(java.util.Set.of());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String lockSystemGroupOwnerRoleForSetup() {
        return lockSystemGroupOwnerRole(java.util.Set.of("GROUP_DIRECTORY", "GROUP_MANAGEMENT"));
    }

    private String lockSystemGroupOwnerRole(java.util.Set<String> requiredCodes) {
        if (groupOwnerRoleCode == null || groupOwnerRoleCode.isBlank()) {
            throw new BusinessException("GROUP_OWNER_ROLE_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }
        BusinessRoles role = roles.lockSystemRoleByCode(groupOwnerRoleCode.trim())
                .orElseThrow(() -> new BusinessException("GROUP_OWNER_ROLE_NOT_CONFIGURED", HttpStatus.CONFLICT));
        entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
        if (!role.isInitialRole() || !"GROUP".equals(role.getRoleScope()) || !"ACTIVE".equals(role.getStatus())
                || !"SYSTEM".equals(role.getOwnerScope()) || role.getOwnerId() != null) {
            throw new BusinessException("GROUP_OWNER_ROLE_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }
        var groupPermissions = new java.util.HashSet<String>();
        for (RolePermissionsAssignment observed : permissions.findLinksForRole(role.getRoleId())) {
            var link = permissions.lockRolePermission(role.getRoleId(), observed.getPermissionId())
                    .orElseThrow(this::denied);
            entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
            var permission = permissions.lockById(link.getPermissionId()).orElseThrow(this::denied);
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            if (link.isActive() && permission.getStatus() == RoleStatus.ACTIVE
                    && permission.getPermissionScope() == PermissionScope.GROUP) {
                groupPermissions.add(permission.getCode());
            }
        }
        if (groupPermissions.isEmpty() || !groupPermissions.containsAll(requiredCodes)) {
            throw new BusinessException("GROUP_OWNER_PERMISSION_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }
        return role.getRoleId();
    }

    @Override
    public InvitationRoleSnapshot inspectInvitationRole(CurrentActorContext actor, String roleId, String targetScope) {
        if (actor == null || roleId == null || targetScope == null)
            throw denied();
        boolean groupInvitation = "GROUP".equals(targetScope);
        if (groupInvitation ? !"GROUP".equals(actor.membershipScope()) || actor.groupId() == null
                : actor.merchantId() == null)
            throw denied();
        BusinessRoles role = roles.findActiveForMerchant(roleId, groupInvitation ? null : actor.merchantId(),
                groupInvitation ? actor.groupId() : groupForMerchant(actor.merchantId())).orElseThrow(this::denied);
        if (groupInvitation && !"GROUP".equals(role.getRoleScope()))
            throw denied();
        if (isProtectedRoleCode(role.getCode()) || role.getVersion() == null)
            throw denied();
        MembershipScope actorScope;
        MembershipScope memberScope;
        RoleScope roleScope;
        try {
            actorScope = MembershipScope.valueOf(actor.membershipScope());
            memberScope = MembershipScope.valueOf(targetScope);
            roleScope = RoleScope.valueOf(role.getRoleScope());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw denied();
        }
        if (!scopeContains(actorScope, memberScope) || !scopeContains(memberScope, roleScope))
            throw denied();
        // Invitation is an indirect role grant. Apply the same classification
        // gate as direct assignment before offering the role or accepting a proof.
        boolean verifiedOwner = "MERCHANT_OWNER".equals(actor.membershipType())
                || "GROUP_OWNER".equals(actor.membershipType())
                || "BUSINESS_OWNER".equals(actor.membershipType());
        List<String> data = new ArrayList<>();
        boolean workable = false;
        for (RolePermissionsAssignment link : permissions.findLinksForRole(roleId)) {
            Permissions permission = link.getPermission();
            if (permission == null)
                throw denied();
            if (link.isActive() && permission.getStatus() == RoleStatus.ACTIVE
                    && policy.isPermissionScopeAllowed(memberScope, roleScope, permission.getPermissionScope())) {
                if (!groupInvitation && !policy.isGrantableForActor(permission.getGrantClassification(),
                        permission.getDelegable(), permission.getPermissionScope(), verifiedOwner)) {
                    throw denied();
                }
                workable = true;
            }
            data.add(permission.getPermissionId() + ":" + permission.getCode() + ":" + permission.getStatus()
                    + ":" + permission.getPermissionScope() + ":" + link.isActive());
        }
        if (!workable)
            throw denied();
        java.util.Collections.sort(data);
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(String.join("\n", data).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return new InvitationRoleSnapshot(roleId, role.getVersion(), java.util.HexFormat.of().formatHex(digest));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private boolean scopeContains(MembershipScope actor, MembershipScope target) {
        return actor == MembershipScope.GROUP || actor == MembershipScope.BUSINESS || actor == target
                || (actor == MembershipScope.MERCHANT && target == MembershipScope.STORE);
    }

    @Override
    public List<InvitationCandidate> invitationCandidates(
            CurrentActorContext actor,
            String targetScope) {

        if (actor == null || targetScope == null
                || actor.membershipId() == null) {
            throw denied();
        }

        MembershipScope actorScope;
        MembershipScope targetMembershipScope;

        try {
            actorScope = MembershipScope.valueOf(
                    actor.membershipScope());

            targetMembershipScope = MembershipScope.valueOf(
                    targetScope);

        } catch (IllegalArgumentException | NullPointerException ex) {
            throw denied();
        }

        if (!scopeContains(actorScope, targetMembershipScope)) {
            throw denied();
        }

        String merchantId;
        String groupId;
        List<String> scopes;

        switch (targetMembershipScope) {
            case GROUP -> {
                if (actorScope != MembershipScope.GROUP
                        || actor.groupId() == null) {
                    throw denied();
                }

                merchantId = null;
                groupId = actor.groupId();
                scopes = List.of("GROUP");
            }

            case MERCHANT, STORE -> {
                if (actor.merchantId() == null) {
                    throw denied();
                }

                merchantId = actor.merchantId();
                groupId = groupForMerchant(merchantId);

                scopes = targetMembershipScope == MembershipScope.STORE
                        ? List.of("STORE")
                        : List.of("MERCHANT", "STORE");
            }

            default -> throw denied();
        }

        List<InvitationCandidate> result = new ArrayList<>();

        for (BusinessRoles role : roles.findInvitationCandidates(
                merchantId, groupId, scopes)) {

            try {
                InvitationRoleSnapshot snapshot = inspectInvitationRole(
                        actor,
                        role.getRoleId(),
                        targetScope);

                result.add(new InvitationCandidate(
                        role.getRoleId(),
                        role.getName(),
                        role.getRoleScope(),
                        snapshot.version()));

            } catch (BusinessException ex) {
                if (!HttpStatus.FORBIDDEN.equals(ex.getStatus())) {
                    throw ex;
                }
            }
        }

        return List.copyOf(result);
    }

    private boolean scopeContains(MembershipScope member, RoleScope role) {
        if (member == MembershipScope.GROUP)
            return role == RoleScope.GROUP || role == RoleScope.MERCHANT || role == RoleScope.STORE;
        if (member == MembershipScope.BUSINESS)
            return true;
        if (member == MembershipScope.MERCHANT)
            return role == RoleScope.MERCHANT || role == RoleScope.STORE;
        return member == MembershipScope.STORE && role == RoleScope.STORE;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RoleSummaryDto lockAssignableRole(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId) {
        CurrentActorContext actor = currentActor();

        var decision = authorization.author("ROLE_ASSIGNMENT", "ROLE", roleId, actor.storeId(), actor.subject());

        if (decision == null || !decision.isAllowed() || !actor.membershipId().equals(decision.membershipId())
                || !java.util.Objects.equals(actor.merchantId(), decision.merchantId()) || roleId == null
                || roleId.isBlank()) {
            throw denied();
        }

        BusinessRoles role = roles.lockById(roleId).orElseThrow(this::denied);

        entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);

        if (!"ACTIVE".equals(role.getStatus()) || isProtectedRoleCode(role.getCode())) {
            throw denied();
        }

        MembershipScope actorScope;
        MembershipScope recipientScope;
        RoleScope roleScope;

        try {
            actorScope = MembershipScope.valueOf(actor.membershipScope());
            recipientScope = MembershipScope.valueOf(targetScope);
            roleScope = RoleScope.valueOf(role.getRoleScope());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw denied();
        }

        if (!policy.canAssignRole(true, actor.membershipId(), targetMembershipId, actorScope, roleScope)
                || !policy.canAssignRole(true, actor.membershipId(), targetMembershipId, recipientScope, roleScope)) {
            throw denied();
        }

        var target = switch (recipientScope) {
            case GROUP -> new OrganizationBranchApi.Branch(targetSpaceId, null, null);
            case MERCHANT -> branches.findActiveMerchantBranch(targetSpaceId).orElseThrow(this::denied);
            case STORE -> branches.findActiveStoreBranch(targetSpaceId).orElseThrow(this::denied);
            default -> throw denied();
        };
        boolean inBranch = switch (actorScope) {
            case GROUP -> actor.groupId() != null && actor.groupId().equals(target.groupId());
            case MERCHANT -> actor.merchantId() != null && actor.merchantId().equals(target.merchantId());
            case STORE -> actor.storeId() != null && actor.storeId().equals(target.storeId())
                    && java.util.Objects.equals(actor.merchantId(), target.merchantId());
            default -> false;
        };
        if (!inBranch || !policy.validRoleOwner(role.isInitialRole(), role.getOwnerScope(), role.getOwnerId(),
                target.merchantId(), target.groupId()))
            throw denied();

        // Khóa các quyền trong cùng transaction để Role được gán thực sự có thể làm
        // việc.
        boolean hasUsablePermission = false;
        for (RolePermissionsAssignment observed : permissions.findLinksForRole(roleId)) {
            RolePermissionsAssignment link = permissions.lockRolePermission(roleId, observed.getPermissionId())
                    .orElseThrow(this::denied);
            entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
            Permissions permission = permissions.lockById(link.getPermissionId()).orElseThrow(this::denied);
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            if (link.isActive() && permission.getStatus() == RoleStatus.ACTIVE
                    && policy.isPermissionScopeAllowed(recipientScope, roleScope, permission.getPermissionScope())) {
                hasUsablePermission = true;
                // Gán Role là grant gián tiếp mọi quyền đang active trong Role:
                // áp cùng ma trận grant_classification như grant trực tiếp
                // (DEC-AUTH). PROTECTED chỉ Owner đã xác thực mới gán được;
                // SERVICE_ONLY/SYSTEM_ONLY/chưa phân loại fail-closed, quản lý
                // có ROLE_ASSIGNMENT không được vòng qua bằng cách gán Role có sẵn.
                String classification = permission.getGrantClassification();
                boolean verifiedOwner = "MERCHANT_OWNER".equals(actor.membershipType())
                        || "GROUP_OWNER".equals(actor.membershipType())
                        || "BUSINESS_OWNER".equals(actor.membershipType());
                if ("PROTECTED".equals(classification) && !verifiedOwner)
                    throw denied();
                if (!"REDELEGABLE".equals(classification) && !"PROTECTED".equals(classification))
                    throw denied();
            }
        }
        if (!hasUsablePermission) {
            throw new BusinessException("ROLE_HAS_NO_ACTIVE_PERMISSION", HttpStatus.CONFLICT);
        }
        return new RoleSummaryDto(role.getRoleId(), role.getCode(), role.getRoleScope());
    }

    @Override
    public boolean isActiveInCurrentWorkspace(String roleId) {
        if (roleId == null || roleId.isBlank()) {
            return false;
        }
        CurrentActorContext actor = currentActor();
        BusinessRoles role = roles.findActiveForMerchant(roleId, actor.merchantId(), groupForActor(actor)).orElse(null);
        return role != null && role.getRoleScope() != null && roleScopes(actor).contains(role.getRoleScope());
    }

    @Override
    public boolean hasActiveRole(CurrentActorContext actor) {
        if (actor == null || (actor.merchantId() == null && actor.groupId() == null))
            return false;
        var roleId = memberContext.findOwnActiveRoleId(actor);
        if (roleId.isEmpty())
            return false;
        var role = roles.findActiveForMerchant(roleId.get(), actor.merchantId(), groupForActor(actor)).orElse(null);
        return role != null && role.getRoleScope() != null && roleScopes(actor).contains(role.getRoleScope());
    }

    @Override
    public boolean hasManagementResponsibility(String roleId, String managementCode, String approvalCode) {
        if (roleId == null)
            return false;
        return permissions.findLinksForRole(roleId).stream()
                .filter(RolePermissionsAssignment::isActive)
                .map(link -> permissions.findById(link.getPermissionId()))
                .flatMap(Optional::stream)
                .anyMatch(permission -> managementCode.equals(permission.getCode())
                        || approvalCode.equals(permission.getCode()));
    }

    private boolean permissionMatchesRoleScope(String roleScope, PermissionScope permissionScope) {
        // BUSINESS dùng chung mọi context nghiệp vụ (họ MEMBER_*/MEMBER_ROLE_*).
        if ("GROUP".equals(roleScope)) {
            return permissionScope == PermissionScope.GROUP || permissionScope == PermissionScope.BUSINESS
                    || permissionScope == PermissionScope.MERCHANT
                    || permissionScope == PermissionScope.STORE;
        }
        if ("BUSINESS".equals(roleScope)) {
            return permissionScope != null;
        }
        if ("MERCHANT".equals(roleScope)) {
            return permissionScope == PermissionScope.BUSINESS
                    || permissionScope == PermissionScope.MERCHANT || permissionScope == PermissionScope.STORE;
        }
        return "STORE".equals(roleScope) && (permissionScope == PermissionScope.BUSINESS
                || permissionScope == PermissionScope.STORE);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockTemplateReplacement(String templateRoleId, String newRoleId, String merchantId) {
        CurrentActorContext actor = currentActor();
        if (!java.util.Objects.equals(actor.merchantId(), merchantId)
                || templateRoleId == null || newRoleId == null || templateRoleId.equals(newRoleId))
            throw denied();
        // Chuyển đổi Commit 1: mã chuẩn mới hoặc mã cũ đều qua, cùng kiểm tra khóa/nhánh.
        var decision = authorization.lockAndAuthorize("MEMBER_ROLE_MANAGE", actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed()) {
            decision = authorization.lockAndAuthorize("ROLE_MANAGEMENT", actor.storeId(), actor.subject());
        }
        if (decision == null || !decision.isAllowed()
                || !actor.membershipId().equals(decision.membershipId())
                || !merchantId.equals(decision.merchantId()))
            throw denied();
        BusinessRoles template = roles.lockById(templateRoleId).orElseThrow(this::denied);
        BusinessRoles copy = roles.lockById(newRoleId).orElseThrow(this::denied);
        entityManager.refresh(template, LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(copy, LockModeType.PESSIMISTIC_WRITE);
        if (!template.isInitialRole() || copy.isInitialRole()
                || !"ACTIVE".equals(template.getStatus()) || !"ACTIVE".equals(copy.getStatus())
                || isProtectedRoleCode(template.getCode()) || isProtectedRoleCode(copy.getCode())
                || !templateRoleId.equals(copy.getSourceRoleId())
                || !java.util.Objects.equals(template.getRoleScope(), copy.getRoleScope())
                || !roleScopes(actor).contains(copy.getRoleScope()))
            throw denied();
        var owner = merchantRoles.lockAssignment(merchantId, newRoleId).orElseThrow(this::denied);
        entityManager.refresh(owner, LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(owner.getStatus()))
            throw denied();
        boolean usable = false;
        for (RolePermissionsAssignment observed : permissions.findLinksForRole(newRoleId)) {
            var link = permissions.lockRolePermission(newRoleId, observed.getPermissionId()).orElseThrow(this::denied);
            entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
            var permission = permissions.lockById(link.getPermissionId()).orElseThrow(this::denied);
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            if (link.isActive() && permission.getStatus() == RoleStatus.ACTIVE) {
                if (!permissionMatchesRoleScope(copy.getRoleScope(), permission.getPermissionScope()))
                    throw denied();
                usable = true;
            }
        }
        if (!usable)
            throw denied();
    }

    private Map<String, List<PermissionsResponse>> permissionsForRoles(List<BusinessRoles> roleList,
            CurrentActorContext actor) {
        Map<String, List<PermissionsResponse>> result = new HashMap<>();
        if (roleList.isEmpty()) {
            return result;
        }
        List<String> roleIds = new ArrayList<>();
        Map<String, String> scopesByRoleId = new HashMap<>();
        for (BusinessRoles role : roleList) {
            roleIds.add(role.getRoleId());
            scopesByRoleId.put(role.getRoleId(), role.getRoleScope());
        }
        for (RolePermissionsAssignment link : permissions.findActiveLinksForRoles(roleIds, RoleStatus.ACTIVE,
                permissionScopes(actor))) {
            Permissions p = link.getPermission();
            String roleScope = scopesByRoleId.get(link.getRoleId());
            if (!permissionMatchesRoleScope(roleScope, p.getPermissionScope())) {
                continue;
            }
            PermissionsResponse dto = PermissionsResponse.builder()
                    .permissionId(p.getPermissionId()).code(p.getCode()).resource(p.getResource())
                    .action(p.getAction()).permissionScope(p.getPermissionScope())
                    .description(p.getDescription()).status(p.getStatus().name()).build();
            result.computeIfAbsent(link.getRoleId(), id -> new ArrayList<>()).add(dto);
        }
        return result;
    }

    private BusinessRolesResponse toResponse(BusinessRoles role, CurrentActorContext actor,
            Map<String, List<PermissionsResponse>> rolePermissions, String ownRoleId) {
        RoleStatus status;
        try {
            status = RoleStatus.valueOf(role.getStatus());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw denied();
        }
        return BusinessRolesResponse.builder()
                .roleId(role.getRoleId()).code(role.getCode()).name(role.getName())
                .description(role.getDescription()).roleScope(role.getRoleScope())
                .status(status).createdAt(role.getCreatedAt()).version(role.getVersion())
                .merchantId(role.isInitialRole() ? null : actor.merchantId())
                .editable(!isProtectedRoleCode(role.getCode()) && !role.getRoleId().equals(ownRoleId)
                        && (!role.isInitialRole() || status == RoleStatus.ACTIVE))
                .statusEditable(!role.isInitialRole() && !isProtectedRoleCode(role.getCode())
                        && !role.getRoleId().equals(ownRoleId))
                .assignable(status == RoleStatus.ACTIVE && !isProtectedRoleCode(role.getCode()))
                .permissions(rolePermissions.getOrDefault(role.getRoleId(), List.of()))
                .build();
    }

    @Override
    public Optional<BusinessRolesResponse> findOwnActiveRole() {
        CurrentActorContext actor = currentActor();
        Optional<String> roleId = memberContext.findOwnActiveRoleId(actor);
        if (roleId.isEmpty()) {
            return Optional.empty();
        }
        BusinessRoles role = roles.findActiveForMerchant(roleId.get(), actor.merchantId(), groupForActor(actor))
                .orElse(null);
        if (role == null || role.getRoleScope() == null || !roleScopes(actor).contains(role.getRoleScope())) {
            return Optional.empty();
        }
        return Optional.of(toResponse(role, actor, permissionsForRoles(List.of(role), actor), roleId.get()));
    }

    @Override
    public List<HistoricalRoleSummary> ownHistoricalRoles(String domain, String assignmentId) {
        var links = members.ownWorkRoles(domain, assignmentId);
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        for (var link : links) {
            if (link.roleId() != null)
                ids.add(link.roleId());
        }
        if (ids.isEmpty())
            return List.of();
        Map<String, BusinessRoles> found = new HashMap<>();
        for (BusinessRoles role : roles.findAllById(ids))
            found.put(role.getRoleId(), role);
        List<HistoricalRoleSummary> result = new ArrayList<>();
        for (String id : ids) {
            BusinessRoles role = found.get(id);
            if (role == null) {
                throw new BusinessException("HISTORICAL_ROLE_NOT_FOUND", HttpStatus.CONFLICT);
            }
            result.add(new HistoricalRoleSummary(role.getRoleId(), role.getCode(), role.getName(),
                    role.getRoleScope(), role.getStatus()));
        }
        return List.copyOf(result);
    }

    @Override
    @RequirePermission(action = "MEMBER_ROLE_READ,ROLE_DIRECTORY", resourceType = "ROLE")
    public Page<BusinessRolesResponse> search(Pageable page, String merchantId, String keyword) {
        CurrentActorContext actor = currentActor();
        if (!java.util.Objects.equals(actor.merchantId(), merchantId)) {
            throw denied();
        }
        String pattern = null;
        if (keyword != null && !keyword.isBlank()) {
            pattern = keyword.trim().toLowerCase(Locale.ROOT);
        }
        Page<BusinessRoles> found = roles.searchManageable(actor.merchantId(), groupForActor(actor), roleScopes(actor),
                pattern, page);
        Map<String, List<PermissionsResponse>> rolePermissions = permissionsForRoles(found.getContent(), actor);
        String ownRoleId = memberContext.findOwnActiveRoleId(actor).orElse(null);
        return found.map(role -> toResponse(role, actor, rolePermissions, ownRoleId));
    }

    @Override
    public Page<BusinessRolesResponse> searchSystemCatalogue(Pageable page, String level, String keyword) {
        CurrentActorContext actor = currentActor();
        if (!"SYSTEM".equals(actor.membershipScope())) {
            throw denied();
        }
        java.util.List<String> scopes = switch (level == null ? "" : level.trim().toUpperCase(Locale.ROOT)) {
            case "ADMIN" -> java.util.List.of("SYSTEM");
            case "CUSTOMER" -> java.util.List.of("GROUP", "MERCHANT", "STORE", "BUSINESS");
            default -> throw new com.posadvance.platform.common.exception.BusinessException(
                    "ROLE_LEVEL_INVALID", org.springframework.http.HttpStatus.BAD_REQUEST);
        };
        String pattern = null;
        if (keyword != null && !keyword.isBlank()) {
            pattern = keyword.trim().toLowerCase(Locale.ROOT);
        }
        var cataloguePage = roles.searchSystemCatalogue(scopes, pattern, page);
        // Batch-fetch permission của cả trang: 2 query thay vì N+1 theo role.
        var roleIds = cataloguePage.getContent().stream().map(BusinessRoles::getRoleId).toList();
        var linksByRole = roleIds.isEmpty() ? java.util.Map.<String, List<RolePermissionsAssignment>>of()
                : permissions.findActiveLinksForCatalogueRoles(roleIds).stream()
                        .collect(java.util.stream.Collectors.groupingBy(RolePermissionsAssignment::getRoleId));
        var permissionIds = linksByRole.values().stream().flatMap(List::stream)
                .map(RolePermissionsAssignment::getPermissionId).distinct().toList();
        var permissionsById = permissionIds.isEmpty() ? java.util.Map.<String, Permissions>of()
                : permissions.findAllById(permissionIds).stream()
                        .collect(java.util.stream.Collectors.toMap(Permissions::getPermissionId, p -> p));
        return cataloguePage.map(role -> {
            BusinessRolesResponse response = new BusinessRolesResponse();
            response.setRoleId(role.getRoleId());
            response.setCode(role.getCode());
            response.setName(role.getName());
            response.setDescription(role.getDescription());
            response.setRoleScope(role.getRoleScope());
            response.setStatus(com.posadvance.platform.authorization.internal.enums.RoleStatus.valueOf(role.getStatus()));
            response.setVersion(role.getVersion());
            // Kèm permission đang gắn để form sửa chọn sẵn đúng tập hiện tại.
            response.setPermissions(linksByRole.getOrDefault(role.getRoleId(), List.of()).stream()
                    .map(link -> permissionsById.get(link.getPermissionId()))
                    .filter(java.util.Objects::nonNull)
                    .map(permission -> com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse
                            .builder().permissionId(permission.getPermissionId()).code(permission.getCode())
                            .permissionScope(permission.getPermissionScope())
                            .status(permission.getStatus().name()).build())
                    .toList());
            return response;
        });
    }

    private BusinessRoles findVisibleRole(CurrentActorContext actor, String roleId) {
        return roles.findManageable(actor.merchantId(), groupForActor(actor), roleId, roleScopes(actor))
                .orElseThrow(this::denied);
    }

    @Override
    @RequirePermission(action = "MEMBER_ROLE_READ,ROLE_DIRECTORY", resourceType = "ROLE", resourceIdParam = "roleId")
    public BusinessRolesResponse detail(String roleId) {
        CurrentActorContext actor = currentActor();
        BusinessRoles role = findVisibleRole(actor, roleId);
        return toResponse(role, actor, permissionsForRoles(List.of(role), actor),
                memberContext.findOwnActiveRoleId(actor).orElse(null));
    }

    private RoleAuditResponse toAuditResponse(RoleChangeAudit audit) {
        return new RoleAuditResponse(audit.getAuditId(), audit.getMerchantId(), audit.getActorMembershipId(),
                audit.getActorIdentityId(), audit.getActorKind(), audit.getTargetMembershipId(), audit.getRoleId(),
                audit.getPermissionId(), audit.getAction(), audit.getBeforeState(), audit.getAfterState(),
                audit.getReason(), audit.getCorrelationId(), audit.getCreatedAt());
    }

    @Override
    @RequirePermission(action = "ROLE_AUDIT_READ", resourceType = "ROLE", resourceIdParam = "roleId")
    public Page<RoleAuditResponse> history(String roleId, Pageable page) {
        CurrentActorContext actor = currentActor();
        findVisibleRole(actor, roleId);
        if ("GROUP".equals(actor.membershipScope())) {
            return audits.findByGroupIdAndRoleId(actor.groupId(), roleId, page).map(this::toAuditResponse);
        }
        return audits.findByMerchantIdAndRoleId(actor.merchantId(), roleId, page).map(this::toAuditResponse);
    }

    @Override
    public Page<RoleAuditResponse> historyForMember(String membershipId, Pageable page) {
        CurrentActorContext actor = currentActor();
        if (membershipId == null || membershipId.isBlank()) {
            throw denied();
        }
        if (!membershipId.equals(actor.membershipId())) {
            // Audit hiện chỉ lưu Merchant, chưa đủ dữ liệu giới hạn lịch sử theo Store.
            if ("STORE".equals(actor.membershipScope())) {
                throw denied();
            }
            var decision = authorization.author("ROLE_AUDIT_READ", "ROLE", null, actor.storeId(), actor.subject());
            if (decision == null || !decision.isAllowed()
                    || !actor.membershipId().equals(decision.membershipId())
                    || !actor.merchantId().equals(decision.merchantId())) {
                throw denied();
            }
        }
        return audits.findByMerchantIdAndTargetMembershipId(actor.merchantId(), membershipId, page)
                .map(this::toAuditResponse);
    }

    @Override
    public Map<String, String> findNamesByIds(java.util.Collection<String> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) return Map.of();
        Map<String, String> result = new HashMap<>();
        roles.findAllById(roleIds).forEach(role -> result.put(role.getRoleId(), role.getName()));
        return result;
    }
}
