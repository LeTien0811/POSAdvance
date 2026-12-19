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
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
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
import org.springframework.context.annotation.Lazy;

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
    private final CustomerRoleVisibility visibility;
    private final MemberRoleImpactApi roleImpact;
    private final GroupQueryApi groups;
    private final MerchantQueryApi merchants;
    private final StoreQueryApi stores;
    // @Lazy phá vòng bean: GroupCapabilityLifecycle -> GroupWriteApiImpl
    // -> BusinessRoleQueryApiImpl -> GroupCapabilityApi. Capability chỉ đọc
    // lúc xử lý request (cổng capability khi khóa role), không cần khi khởi
    // tạo bean; lombok.config đã khai copyableAnnotations để @Lazy sang tham
    // số constructor do @RequiredArgsConstructor sinh ra.
    @Lazy
    private final GroupCapabilityApi capabilities;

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
        if (actor == null || targetScope == null) throw denied();
        String targetSpaceId = switch (targetScope) {
            case "GROUP" -> actor.groupId();
            case "STORE" -> actor.storeId();
            default -> actor.merchantId();
        };
        return inspectInvitationRole(actor, roleId, targetScope, targetSpaceId);
    }

    @Override
    public InvitationRoleSnapshot inspectInvitationRole(CurrentActorContext actor, String roleId, String targetScope,
            String targetSpaceId) {
        if (actor == null) throw denied();
        return inspectInvitationRoleInternal(actor, roleId, targetScope, targetSpaceId, null);
    }

    @Override
    public InvitationRoleSnapshot inspectInvitationRoleForTarget(String roleId, String targetScope,
            String targetSpaceId, boolean verifiedOwner) {
        return inspectInvitationRoleInternal(null, roleId, targetScope, targetSpaceId, verifiedOwner);
    }

    @Override
    public boolean verifiedOwnerForTarget(CurrentActorContext actor, String targetScope, String targetSpaceId) {
        var branch = targetBranch(targetScope, targetSpaceId);
        return visibility.isVerifiedOwner(actor, branch.groupId(), branch.merchantId());
    }

    /**
     * Nhánh tổ chức đích suy từ chính đích, không dựa actor.groupId() (actor
     * STORE/MERCHANT luôn có groupId null dù Merchant thuộc Group).
     */
    private OrganizationBranchApi.Branch targetBranch(String targetScope, String targetSpaceId) {
        if (targetScope == null || targetSpaceId == null || targetSpaceId.isBlank()) throw denied();
        return switch (targetScope) {
            case "GROUP" -> {
                groups.findById(targetSpaceId).filter(group -> "ACTIVE".equals(group.status()))
                        .orElseThrow(this::roleNotFound);
                yield new OrganizationBranchApi.Branch(targetSpaceId, null, null);
            }
            case "MERCHANT" -> branches.findActiveMerchantBranch(targetSpaceId).orElseThrow(this::roleNotFound);
            case "STORE" -> branches.findActiveStoreBranch(targetSpaceId).orElseThrow(this::roleNotFound);
            default -> throw denied();
        };
    }

    private BusinessException roleNotFound() {
        return new BusinessException("Không tìm thấy role trong phạm vi tổ chức đích.",
                HttpStatus.NOT_FOUND, "ROLE_NOT_FOUND");
    }

    private BusinessException roleNotAssignable(String reason) {
        return new BusinessException(reason, HttpStatus.FORBIDDEN, "ROLE_NOT_ASSIGNABLE_TO_TARGET");
    }

    /**
     * Phương án A: đích Store chỉ nhận PRESET_* hợp lệ, role dùng chung pool
     * (tạo ở cấp sở hữu pool/cấp cha của đích hoặc legacy chưa ghi
     * createdScope), hoặc role riêng của chính đích
     * (createdScope = targetScope và createdSpaceId = targetId). Role riêng
     * của Store anh em bị chặn dù actor ở cấp Group nhìn thấy cả hai.
     */
    private void requireOptionA(BusinessRoles role, String targetScope,
            OrganizationBranchApi.Branch branch) {
        if (visibility.isSystemTemplate(role)) {
            if ("STORE".equals(targetScope)
                    && (role.getCode() == null || !role.getCode().startsWith("PRESET_"))) {
                throw roleNotAssignable(
                        "Role mẫu này không phải preset dành cho cửa hàng nên không gán được cho cửa hàng đích.");
            }
            return;
        }
        String createdScope = role.getCreatedScope();
        if (createdScope == null || createdScope.isBlank()) return; // Dữ liệu legacy dùng chung pool.
        boolean sharedOrOwn = ("GROUP".equals(createdScope) && branch.groupId() != null
                && branch.groupId().equals(role.getCreatedSpaceId()))
                || ("MERCHANT".equals(createdScope) && branch.merchantId() != null
                        && branch.merchantId().equals(role.getCreatedSpaceId()))
                || ("STORE".equals(createdScope) && branch.storeId() != null
                        && branch.storeId().equals(role.getCreatedSpaceId()));
        if (!sharedOrOwn) {
            throw roleNotAssignable(
                    "Role này thuộc riêng một tổ chức khác nên không gán được cho tổ chức đích.");
        }
    }

    private InvitationRoleSnapshot inspectInvitationRoleInternal(CurrentActorContext actor, String roleId,
            String targetScope, String targetSpaceId, Boolean verifiedOwnerOverride) {
        if (roleId == null || roleId.isBlank() || targetScope == null) throw denied();
        var branch = targetBranch(targetScope, targetSpaceId);
        MembershipScope memberScope;
        try {
            memberScope = MembershipScope.valueOf(targetScope);
        } catch (IllegalArgumentException ex) {
            throw denied();
        }
        if (actor != null) {
            MembershipScope actorScope;
            try {
                actorScope = MembershipScope.valueOf(actor.membershipScope());
            } catch (IllegalArgumentException | NullPointerException ex) {
                throw denied();
            }
            if (!scopeContains(actorScope, memberScope)) throw denied();
            boolean inBranch = switch (actorScope) {
                case GROUP -> actor.groupId() != null && actor.groupId().equals(branch.groupId());
                case MERCHANT, BUSINESS -> actor.merchantId() != null
                        && actor.merchantId().equals(branch.merchantId());
                case STORE -> actor.storeId() != null && actor.storeId().equals(branch.storeId())
                        && java.util.Objects.equals(actor.merchantId(), branch.merchantId());
                default -> false;
            };
            if (!inBranch) throw roleNotFound();
        }
        BusinessRoles role = roles.findActiveForMerchant(roleId, branch.merchantId(), branch.groupId())
                .orElseThrow(() -> {
                    // Role nhìn thấy trong pool nhưng đã ngừng dùng: 403 kèm lý
                    // do; ngoài pool hoặc không tồn tại: 404 như nhau.
                    var existing = roles.findById(roleId).orElse(null);
                    if (existing != null && !"ACTIVE".equals(existing.getStatus())
                            && policy.validRoleOwner(existing.isInitialRole(), existing.getOwnerScope(),
                                    existing.getOwnerId(), branch.merchantId(), branch.groupId())) {
                        return roleNotAssignable("Role đã ngừng sử dụng nên không gán được nữa.");
                    }
                    return roleNotFound();
                });
        if (isProtectedRoleCode(role.getCode()) || role.getVersion() == null) {
            throw roleNotAssignable("Role này không được gán qua lời mời.");
        }
        RoleScope roleScope;
        try {
            roleScope = RoleScope.valueOf(role.getRoleScope());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw denied();
        }
        if ("GROUP".equals(targetScope) && !"GROUP".equals(role.getRoleScope())) {
            throw roleNotAssignable("Lời mời vào Group chỉ gán được role cấp Group.");
        }
        if (!scopeContains(memberScope, roleScope)) {
            throw roleNotAssignable("Cấp của role không khớp với tổ chức đích.");
        }
        requireOptionA(role, targetScope, branch);
        // Lời mời là grant gián tiếp ở mọi cấp: cùng trần grant_classification
        // như gán trực tiếp, PROTECTED chỉ Owner đã xác minh của đúng tổ chức
        // đích, tại tạo, duyệt và chấp nhận.
        boolean verifiedOwner = verifiedOwnerOverride != null ? verifiedOwnerOverride
                : visibility.isVerifiedOwner(actor, branch.groupId(), branch.merchantId());
        List<String> data = new ArrayList<>();
        boolean workable = false;
        var requiredCapabilities = new java.util.TreeSet<String>();
        for (RolePermissionsAssignment link : permissions.findLinksForRole(roleId)) {
            Permissions permission = link.getPermission();
            if (permission == null) throw denied();
            if (link.isActive() && permission.getStatus() == RoleStatus.ACTIVE
                    && policy.isPermissionScopeAllowed(memberScope, roleScope, permission.getPermissionScope())) {
                if (!policy.isGrantableForActor(permission.getGrantClassification(),
                        permission.getDelegable(), permission.getPermissionScope(), verifiedOwner)) {
                    throw roleNotAssignable(
                            "Role chứa quyền vượt trần cấp phát của người mời nên không gán được.");
                }
                String capability = PermissionQueryApiImpl.requiredCapability(permission);
                if (capability != null) requiredCapabilities.add(capability);
                workable = true;
            }
            data.add(permission.getPermissionId() + ":" + permission.getCode() + ":" + permission.getStatus()
                    + ":" + permission.getPermissionScope() + ":" + link.isActive());
        }
        if (!workable) {
            throw roleNotAssignable("Role không còn quyền khả dụng cho tổ chức đích.");
        }
        // Capability của tổ chức đích: Merchant thuộc Group phải đã chọn và
        // còn hiệu lực; Merchant độc lập chưa có mô hình chọn capability nên
        // không suy diễn chặn tại đây.
        if (branch.groupId() != null && !requiredCapabilities.isEmpty()) {
            // Đọc thuần tập capability đã chọn, không dùng state(): state()
            // khóa ghi Group (SELECT FOR UPDATE) nên vỡ trong transaction
            // read-only của GET role-candidates (lỗi 500). Effective đòi
            // Selected nên xét Selected là đủ cho cổng mời này.
            var selected = capabilities.selectedCapabilities(branch.groupId());
            for (String capability : requiredCapabilities) {
                if (selected == null
                        || !selected.contains(GroupCapabilityApi.Capability.valueOf(capability))) {
                    throw roleNotAssignable(
                            "Tổ chức đích chưa bật chức năng tương ứng với quyền của role này.");
                }
            }
        }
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
    public List<InvitationCandidate> invitationCandidates(CurrentActorContext actor, String targetScope) {
        if (actor == null || targetScope == null) throw denied();
        String targetSpaceId = switch (targetScope) {
            case "GROUP" -> actor.groupId();
            case "STORE" -> actor.storeId();
            default -> actor.merchantId();
        };
        // Đường cũ chỉ trả role gán được để không đổi trải nghiệm hiện tại.
        return invitationCandidates(actor, targetScope, targetSpaceId).stream()
                .filter(InvitationCandidate::assignable).toList();
    }

    @Override
    public List<InvitationCandidate> invitationCandidates(CurrentActorContext actor, String targetScope,
            String targetSpaceId) {
        if (actor == null || targetScope == null || actor.membershipId() == null) throw denied();
        var branch = targetBranch(targetScope, targetSpaceId);
        List<String> scopes = switch (targetScope) {
            case "GROUP" -> List.of("GROUP");
            case "STORE" -> List.of("STORE");
            case "MERCHANT" -> List.of("MERCHANT", "STORE");
            default -> throw denied();
        };
        List<InvitationCandidate> result = new ArrayList<>();
        for (BusinessRoles role : roles.findInvitationCandidates(branch.merchantId(), branch.groupId(), scopes)) {
            try {
                InvitationRoleSnapshot snapshot = inspectInvitationRole(actor, role.getRoleId(), targetScope,
                        targetSpaceId);
                result.add(new InvitationCandidate(role.getRoleId(), role.getName(), role.getRoleScope(),
                        snapshot.version(), true, null));
            } catch (BusinessException ex) {
                if (HttpStatus.NOT_FOUND.equals(ex.getStatus())) continue;
                if (!HttpStatus.FORBIDDEN.equals(ex.getStatus())) throw ex;
                result.add(new InvitationCandidate(role.getRoleId(), role.getName(), role.getRoleScope(),
                        role.getVersion() == null ? 0L : role.getVersion(), false, ex.getMessage()));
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
        // Mã ROLE_ASSIGNMENT cũ không có seed nên cổng cũ fail-closed chết;
        // caller (kích hoạt kỳ/member, gia hạn đổi role) tự phân quyền bằng
        // mã thật của thao tác đó, hàm này chỉ khóa role và xét trần grant.
        // Đổi role trực tiếp từ danh bạ đi lockRoleForWorkingChange.
        return lockRoleGrant(roleId, targetMembershipId, targetScope, targetSpaceId, null,
                CapabilityGate.NONE, false);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RoleSummaryDto lockRoleForWorkingChange(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId) {
        // Quyền gán role thật đã seed là ROLE_ASSIGN; kèm Phương án A và
        // capability tổ chức đích như đường mời (commit 1).
        return lockRoleGrant(roleId, targetMembershipId, targetScope, targetSpaceId, "ROLE_ASSIGN",
                CapabilityGate.GROUP_ONLY, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RoleSummaryDto lockReplacementRole(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId) {
        return lockRoleGrant(roleId, targetMembershipId, targetScope, targetSpaceId, "MEMBER_ROLE_MANAGE",
                CapabilityGate.STRICT, false);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RoleSummaryDto lockRenewalRole(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId) {
        // Caller (WorkingRenewalService) đã xác minh quản lý trong nhánh +
        // STAFF_MANAGE/MEMBER_MANAGE dưới fence/branch/member lock.
        return lockRoleGrant(roleId, targetMembershipId, targetScope, targetSpaceId, null,
                CapabilityGate.NONE, false);
    }

    /** Cách xét capability tổ chức đích của từng đường grant. */
    private enum CapabilityGate {
        /** Không xét (kích hoạt lại/gia hạn giữ role đã qua cổng khi gán). */
        NONE,
        /** Chỉ xét khi đích thuộc Group, khớp inspectInvitationRole. */
        GROUP_ONLY,
        /** Merchant độc lập cũng fail-closed, khớp tạo/sao chép role. */
        STRICT
    }

    /**
     * Cổng grant gián tiếp dùng chung cho gán working, thay thế khi ngừng
     * dùng và gia hạn: role ACTIVE đúng pool/nhánh đích, mọi permission
     * ACTIVE đúng scope phải qua grant_classification (PROTECTED chỉ Owner
     * đã xác minh của đúng tổ chức đích; SYSTEM_ONLY/SERVICE_ONLY/chưa
     * phân loại fail-closed). Đường thay thế xét thêm capability đã chọn.
     */
    private RoleSummaryDto lockRoleGrant(String roleId, String targetMembershipId, String targetScope,
            String targetSpaceId, String authority, CapabilityGate capabilityGate, boolean optionA) {
        CurrentActorContext actor = currentActor();
        if (roleId == null || roleId.isBlank()) throw denied();
        if ("ROLE_ASSIGN".equals(authority)) {
            var decision = authorization.author(authority, "ROLE", roleId, actor.storeId(), actor.subject());
            if (decision == null || !decision.isAllowed()
                    || !actor.membershipId().equals(decision.membershipId())
                    || !java.util.Objects.equals(actor.merchantId(), decision.merchantId())) {
                throw denied();
            }
        } else if ("MEMBER_ROLE_MANAGE".equals(authority)) {
            var decision = authorization.lockAndAuthorize(authority, actor.storeId(), actor.subject());
            if (decision == null || !decision.isAllowed()) {
                decision = authorization.lockAndAuthorize("ROLE_MANAGEMENT", actor.storeId(), actor.subject());
            }
            if (decision == null || !decision.isAllowed()
                    || !actor.membershipId().equals(decision.membershipId())
                    || !java.util.Objects.equals(actor.merchantId(), decision.merchantId())) {
                throw denied();
            }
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
            case MERCHANT, BUSINESS -> actor.merchantId() != null
                    && actor.merchantId().equals(target.merchantId());
            case STORE -> actor.storeId() != null && actor.storeId().equals(target.storeId())
                    && java.util.Objects.equals(actor.merchantId(), target.merchantId());
            default -> false;
        };
        if (!inBranch || !policy.validRoleOwner(role.isInitialRole(), role.getOwnerScope(), role.getOwnerId(),
                target.merchantId(), target.groupId()))
            throw denied();
        // Đổi role từ danh bạ: cùng Phương án A với lời mời, role riêng của
        // Store/Merchant anh em không gán được cho đích dù actor cấp cha
        // nhìn thấy cả hai.
        if (optionA) requireOptionA(role, targetScope, target);

        boolean verifiedOwner = visibility.isVerifiedOwner(actor, target.groupId(), target.merchantId());
        boolean hasUsablePermission = false;
        var requiredCapabilities = new java.util.TreeSet<String>();
        // Khóa link rồi permission theo id tăng dần.
        var linkIds = new java.util.TreeSet<String>();
        var activeLinkIds = new java.util.TreeSet<String>();
        for (RolePermissionsAssignment observed : permissions.findLinksForRole(roleId)) {
            RolePermissionsAssignment link = permissions.lockRolePermission(roleId, observed.getPermissionId())
                    .orElseThrow(this::denied);
            entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
            linkIds.add(link.getPermissionId());
            if (link.isActive()) activeLinkIds.add(link.getPermissionId());
        }
        for (String permissionId : linkIds) {
            Permissions permission = permissions.lockById(permissionId).orElseThrow(this::denied);
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            if (activeLinkIds.contains(permissionId) && permission.getStatus() == RoleStatus.ACTIVE
                    && policy.isPermissionScopeAllowed(recipientScope, roleScope, permission.getPermissionScope())) {
                hasUsablePermission = true;
                if (!policy.isGrantableForActor(permission.getGrantClassification(),
                        permission.getDelegable(), permission.getPermissionScope(), verifiedOwner)) {
                    throw denied();
                }
                String capability = PermissionQueryApiImpl.requiredCapability(permission);
                if (capability != null) requiredCapabilities.add(capability);
            }
        }
        if (!hasUsablePermission) {
            throw new BusinessException("ROLE_HAS_NO_ACTIVE_PERMISSION", HttpStatus.CONFLICT);
        }
        if (capabilityGate != CapabilityGate.NONE
                && (capabilityGate == CapabilityGate.STRICT || target.groupId() != null)) {
            for (String capability : requiredCapabilities) {
                // STRICT: Merchant độc lập không có Group/capability đã
                // chọn nên fail-closed khớp tạo/sao chép/kích hoạt lại.
                // GROUP_ONLY: đích thuộc Group mới xét, khớp đường mời;
                // Merchant độc lập chưa có mô hình chọn capability.
                if (target.groupId() == null) throw denied();
                var state = capabilities.state(target.groupId(), target.merchantId(), target.storeId(),
                        GroupCapabilityApi.Capability.valueOf(capability));
                if (state == null || (!state.selected() && !state.effective())) throw denied();
            }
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
        // Khóa hai role theo roleId tăng dần như mọi đường ghi role.
        var lockedRoles = new java.util.TreeMap<String, BusinessRoles>();
        for (String roleId : new java.util.TreeSet<>(java.util.List.of(templateRoleId, newRoleId))) {
            BusinessRoles locked = roles.lockById(roleId).orElseThrow(this::denied);
            entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
            lockedRoles.put(roleId, locked);
        }
        BusinessRoles template = lockedRoles.get(templateRoleId);
        BusinessRoles copy = lockedRoles.get(newRoleId);
        var context = visibility.resolve(actor);
        if (!visibility.isSystemTemplate(template) || copy.isInitialRole()
                || !"ACTIVE".equals(template.getStatus()) || !"ACTIVE".equals(copy.getStatus())
                || isProtectedRoleCode(template.getCode()) || isProtectedRoleCode(copy.getCode())
                || !templateRoleId.equals(copy.getSourceRoleId())
                || !java.util.Objects.equals(template.getRoleScope(), copy.getRoleScope())
                || !roleScopes(actor).contains(copy.getRoleScope())
                || !policy.validRoleOwner(false, copy.getOwnerScope(), copy.getOwnerId(),
                        merchantId, context.groupId())
                || !visibility.hasStewardship(context, copy))
            throw denied();
        var owner = merchantRoles.lockAssignment(merchantId, newRoleId).orElseThrow(this::denied);
        entityManager.refresh(owner, LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(owner.getStatus()))
            throw denied();
        // Đường legacy cũng là grant gián tiếp: trần classification theo
        // Owner đúng Merchant/Group, không vòng qua bằng link cũ.
        boolean verifiedOwner = visibility.isVerifiedOwner(actor, context);
        boolean usable = false;
        var linkIds = new java.util.TreeSet<String>();
        var activeLinkIds = new java.util.TreeSet<String>();
        for (RolePermissionsAssignment observed : permissions.findLinksForRole(newRoleId)) {
            var link = permissions.lockRolePermission(newRoleId, observed.getPermissionId()).orElseThrow(this::denied);
            entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
            linkIds.add(link.getPermissionId());
            if (link.isActive()) activeLinkIds.add(link.getPermissionId());
        }
        for (String permissionId : linkIds) {
            var permission = permissions.lockById(permissionId).orElseThrow(this::denied);
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            if (activeLinkIds.contains(permissionId) && permission.getStatus() == RoleStatus.ACTIVE) {
                if (!permissionMatchesRoleScope(copy.getRoleScope(), permission.getPermissionScope())
                        || !policy.isGrantableForActor(permission.getGrantClassification(),
                                permission.getDelegable(), permission.getPermissionScope(), verifiedOwner))
                    throw denied();
                usable = true;
            }
        }
        if (!usable)
            throw denied();
    }


    /** Actor có quyền quản lý role (mã mới hoặc mã cũ chuyển đổi) không. */
    private boolean canManageRoles(CurrentActorContext actor) {
        var decision = authorization.author("MEMBER_ROLE_MANAGE", "ROLE", null,
                actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed()) {
            decision = authorization.author("ROLE_MANAGEMENT", "ROLE", null,
                    actor.storeId(), actor.subject());
        }
        return decision != null && decision.isAllowed()
                && actor.membershipId().equals(decision.membershipId());
    }

    /**
     * Dựng response đọc cho một trang role: batch permission (một query,
     * guard IN rỗng), holderCount giới hạn context, tên tổ chức sở hữu/
     * không gian tạo, cờ thao tác theo stewardship + quyền quản lý.
     */
    private Map<String, BusinessRolesResponse> toResponses(List<BusinessRoles> roleList,
            CurrentActorContext actor, CustomerRoleVisibility.Context context) {
        Map<String, BusinessRolesResponse> result = new HashMap<>();
        if (roleList.isEmpty()) {
            return result;
        }
        List<String> roleIds = roleList.stream().map(BusinessRoles::getRoleId).distinct().toList();
        Map<String, String> scopesByRoleId = new HashMap<>();
        roleList.forEach(role -> scopesByRoleId.put(role.getRoleId(), role.getRoleScope()));

        boolean verifiedOwner = visibility.isVerifiedOwner(actor, context);
        java.util.Set<String> selectedCapabilities = capabilities
                .selectedCapabilities(context.groupId()).stream()
                .map(GroupCapabilityApi.Capability::name)
                .collect(java.util.stream.Collectors.toSet());

        Map<String, List<PermissionsResponse>> permissionsByRole = new HashMap<>();
        Map<String, Boolean> assignableByRole = new HashMap<>();
        List<PermissionScope> scopes = permissionScopes(actor);
        if (!roleIds.isEmpty() && !scopes.isEmpty()) {
            for (RolePermissionsAssignment link : permissions.findActiveLinksForRoles(roleIds,
                    RoleStatus.ACTIVE, scopes)) {
                Permissions permission = link.getPermission();
                if (permission == null
                        || !permissionMatchesRoleScope(scopesByRoleId.get(link.getRoleId()),
                                permission.getPermissionScope())) {
                    continue;
                }
                String capability = PermissionQueryApiImpl.requiredCapability(permission);
                String reason = policy.grantDisabledReason(permission.getGrantClassification(),
                        permission.getPermissionScope(), true, verifiedOwner, capability,
                        capability == null || selectedCapabilities.contains(capability));
                permissionsByRole.computeIfAbsent(link.getRoleId(), id -> new ArrayList<>())
                        .add(PermissionsResponse.builder()
                                .permissionId(permission.getPermissionId()).code(permission.getCode())
                                .resource(permission.getResource()).action(permission.getAction())
                                .permissionScope(permission.getPermissionScope())
                                .description(permission.getDescription())
                                .status(permission.getStatus().name())
                                .grantClassification(permission.getGrantClassification())
                                .requiredCapability(capability)
                                .grantable(reason == null)
                                .disabledReason(reason)
                                .version(permission.getVersion())
                                .build());
                // Gán role là grant gián tiếp: role chứa permission ngoài trần
                // classification của actor thì không assignable (khớp
                // lockAssignableRole; capability không xét ở đường gán).
                boolean classificationGrantable = policy.isGrantableForActor(
                        permission.getGrantClassification(), permission.getDelegable(),
                        permission.getPermissionScope(), verifiedOwner);
                assignableByRole.merge(link.getRoleId(), classificationGrantable, Boolean::logicalAnd);
            }
        }

        Map<String, Long> holders = holderCounts(roleIds, context);
        Map<String, String> names = organizationNames(roleList);
        boolean canManage = canManageRoles(actor);
        String ownRoleId = memberContext.findOwnActiveRoleId(actor).orElse(null);

        for (BusinessRoles role : roleList) {
            RoleStatus status;
            try {
                status = RoleStatus.valueOf(role.getStatus());
            } catch (IllegalArgumentException | NullPointerException ex) {
                throw denied();
            }
            boolean template = visibility.isSystemTemplate(role);
            boolean protectedCode = isProtectedRoleCode(role.getCode());
            boolean own = role.getRoleId().equals(ownRoleId);
            boolean stewardship = visibility.hasStewardship(context, role);
            boolean editable = canManage && stewardship && !protectedCode && !own;
            String disabledReason = editable ? null
                    : protectedCode ? "ROLE_PROTECTED"
                    : own ? "OWN_ROLE"
                    : template ? "SYSTEM_TEMPLATE_COPY_ONLY"
                    : !canManage ? "ROLE_MANAGE_PERMISSION_REQUIRED"
                    : "ROLE_STEWARDSHIP_DENIED";
            result.put(role.getRoleId(), BusinessRolesResponse.builder()
                    .roleId(role.getRoleId()).code(role.getCode()).name(role.getName())
                    .description(role.getDescription()).roleScope(role.getRoleScope())
                    .status(status).createdAt(role.getCreatedAt()).version(role.getVersion())
                    .merchantId(template ? null : actor.merchantId())
                    .sourceKind(visibility.sourceKind(role))
                    .ownerScope(role.getOwnerScope()).ownerId(role.getOwnerId())
                    .ownerName(template ? "Hệ thống"
                            : names.get(nameKey(role.getOwnerScope(), role.getOwnerId())))
                    .createdScope(role.getCreatedScope())
                    .createdSpaceId(role.getCreatedSpaceId())
                    .createdSpaceName(names.get(nameKey(role.getCreatedScope(), role.getCreatedSpaceId())))
                    .sourceRoleId(role.getSourceRoleId())
                    .holderCount(holders.getOrDefault(role.getRoleId(), 0L))
                    .editable(editable)
                    .statusEditable(editable)
                    .copyable(canManage && status == RoleStatus.ACTIVE && !protectedCode && !own)
                    .assignable(status == RoleStatus.ACTIVE && !protectedCode
                            && Boolean.TRUE.equals(assignableByRole.get(role.getRoleId())))
                    .disabledReason(disabledReason)
                    .permissions(permissionsByRole.getOrDefault(role.getRoleId(), List.of()))
                    .build());
        }
        return result;
    }

    private String nameKey(String scope, String id) {
        return scope == null || id == null ? null : scope + ":" + id;
    }

    /** Tên Group/Merchant/Store cho owner/created, batch theo từng loại. */
    private Map<String, String> organizationNames(List<BusinessRoles> roleList) {
        java.util.Set<String> groupIds = new java.util.HashSet<>();
        java.util.Set<String> merchantIds = new java.util.HashSet<>();
        java.util.Set<String> storeIds = new java.util.HashSet<>();
        for (BusinessRoles role : roleList) {
            collectNameId(groupIds, merchantIds, storeIds, role.getOwnerScope(), role.getOwnerId());
            collectNameId(groupIds, merchantIds, storeIds, role.getCreatedScope(), role.getCreatedSpaceId());
        }
        Map<String, String> names = new HashMap<>();
        if (!groupIds.isEmpty()) {
            groups.findByIds(groupIds).forEach(group ->
                    names.put(nameKey("GROUP", group.groupId()), group.name()));
        }
        if (!merchantIds.isEmpty()) {
            merchants.findByIds(merchantIds).forEach((id, merchant) ->
                    names.put(nameKey("MERCHANT", id), merchant.displayName()));
        }
        if (!storeIds.isEmpty()) {
            stores.findStoresByIds(storeIds).forEach((id, store) ->
                    names.put(nameKey("STORE", id), store.storeName()));
        }
        return names;
    }

    private void collectNameId(java.util.Set<String> groupIds, java.util.Set<String> merchantIds,
            java.util.Set<String> storeIds, String scope, String id) {
        if (scope == null || id == null || id.isBlank()) {
            return;
        }
        switch (scope) {
            case "GROUP" -> groupIds.add(id);
            case "MERCHANT", "BUSINESS" -> merchantIds.add(id);
            case "STORE" -> storeIds.add(id);
            default -> {
            }
        }
    }

    /** Holder chỉ trong nhánh context: GROUP thấy cả nhánh, STORE chỉ Store mình. */
    private Map<String, Long> holderCounts(List<String> roleIds,
            CustomerRoleVisibility.Context context) {
        if (roleIds.isEmpty()) {
            return Map.of();
        }
        List<String> groupIds = List.of();
        List<String> merchantIds = List.of();
        List<String> storeIds = List.of();
        switch (context.type()) {
            case "GROUP" -> {
                groupIds = List.of(context.groupId());
                merchantIds = branches.findActiveMerchantIdsInGroup(context.groupId());
                storeIds = merchantIds.stream()
                        .flatMap(merchantId -> branches.findActiveStoreIdsInMerchant(merchantId).stream())
                        .distinct().toList();
            }
            case "MERCHANT", "BUSINESS" -> {
                merchantIds = List.of(context.merchantId());
                storeIds = branches.findActiveStoreIdsInMerchant(context.merchantId());
            }
            case "STORE" -> storeIds = List.of(context.storeId());
            default -> {
                return Map.of();
            }
        }
        return roleImpact.countHoldersInSpaces(roleIds, groupIds, merchantIds, storeIds);
    }

    @Override
    public Optional<BusinessRolesResponse> findOwnActiveRole() {
        CurrentActorContext actor = currentActor();
        Optional<String> roleId = memberContext.findOwnActiveRoleId(actor);
        if (roleId.isEmpty()) {
            return Optional.empty();
        }
        CustomerRoleVisibility.Context context = visibility.resolve(actor);
        BusinessRoles role = roles.findVisible(context.poolScope(), context.poolId(),
                roleId.get(), context.visibleRoleScopes()).orElse(null);
        if (role == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(toResponses(List.of(role), actor, context).get(role.getRoleId()));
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
    public Page<BusinessRolesResponse> search(Pageable page, String keyword, String source,
            String roleScope, String status) {
        CurrentActorContext actor = currentActor();
        CustomerRoleVisibility.Context context = visibility.resolve(actor);
        String sourceFilter = normalizeSource(source);
        String roleScopeFilter = normalizeRoleScope(roleScope);
        String statusFilter = normalizeStatus(status);
        if (roleScopeFilter != null && !context.visibleRoleScopes().contains(roleScopeFilter)) {
            // Scope ngoài context không lộ role nào; trả trang rỗng như bộ lọc
            // không khớp thay vì tiết lộ cấu trúc nhánh khác.
            return Page.empty(page);
        }
        String pattern = keyword == null || keyword.isBlank() ? null
                : keyword.trim().toLowerCase(Locale.ROOT);
        Page<BusinessRoles> found = roles.searchVisible(context.poolScope(), context.poolId(),
                context.visibleRoleScopes(), sourceFilter, roleScopeFilter, statusFilter,
                pattern, page);
        Map<String, BusinessRolesResponse> responses = toResponses(found.getContent(), actor, context);
        return found.map(role -> responses.get(role.getRoleId()));
    }

    private String normalizeSource(String source) {
        if (source == null || source.isBlank() || "ALL".equalsIgnoreCase(source.trim())) {
            return null;
        }
        String normalized = source.trim().toUpperCase(Locale.ROOT);
        if (!CustomerRoleVisibility.SOURCE_SYSTEM_TEMPLATE.equals(normalized)
                && !CustomerRoleVisibility.SOURCE_ORGANIZATION.equals(normalized)) {
            throw new BusinessException("ROLE_SOURCE_INVALID", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String normalizeRoleScope(String roleScope) {
        if (roleScope == null || roleScope.isBlank()) {
            return null;
        }
        String normalized = roleScope.trim().toUpperCase(Locale.ROOT);
        if (!List.of("GROUP", "MERCHANT", "STORE", "BUSINESS").contains(normalized)) {
            throw new BusinessException("ROLE_SCOPE_INVALID", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new BusinessException("ROLE_STATUS_INVALID", HttpStatus.BAD_REQUEST);
        }
        return normalized;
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

    private BusinessRoles findVisibleRole(CustomerRoleVisibility.Context context, String roleId) {
        if (roleId == null || roleId.isBlank()) {
            throw visibility.notFound();
        }
        return roles.findVisible(context.poolScope(), context.poolId(), roleId.trim(),
                context.visibleRoleScopes()).orElseThrow(visibility::notFound);
    }

    @Override
    @RequirePermission(action = "MEMBER_ROLE_READ,ROLE_DIRECTORY", resourceType = "ROLE", resourceIdParam = "roleId")
    public BusinessRolesResponse detail(String roleId) {
        CurrentActorContext actor = currentActor();
        CustomerRoleVisibility.Context context = visibility.resolve(actor);
        BusinessRoles role = findVisibleRole(context, roleId);
        return toResponses(List.of(role), actor, context).get(role.getRoleId());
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
        CustomerRoleVisibility.Context context = visibility.resolve(actor);
        BusinessRoles role = findVisibleRole(context, roleId);
        if ("GROUP".equals(context.type())) {
            return audits.findByGroupIdAndRoleId(context.groupId(), role.getRoleId(), page)
                    .map(this::toAuditResponse);
        }
        return audits.findByMerchantIdAndRoleId(context.merchantId(), role.getRoleId(), page)
                .map(this::toAuditResponse);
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

    @Override
    public Map<String, RoleDirectorySummary> findSummariesByIds(java.util.Collection<String> roleIds) {
        // Guard rỗng trước IN (): danh bạ trang trống không truy vấn role.
        if (roleIds == null || roleIds.isEmpty()) return Map.of();
        Map<String, RoleDirectorySummary> result = new HashMap<>();
        roles.findAllById(roleIds).forEach(role -> result.put(role.getRoleId(),
                new RoleDirectorySummary(role.getRoleId(), role.getName(), role.getCode(),
                        role.getRoleScope())));
        return result;
    }
}
