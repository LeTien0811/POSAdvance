package com.posadvance.platform.authorization.internal.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.permission.PermissionRequest;
import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.dto.role.CreateBusinessRoleRequest;
import com.posadvance.platform.authorization.api.dto.role.UpdateBusinessRoleRequest;
import com.posadvance.platform.authorization.api.role.BusinessRoleWriteApi;
import com.posadvance.platform.authorization.internal.entity.BusinessRoles;
import com.posadvance.platform.authorization.internal.entity.Permissions;
import com.posadvance.platform.authorization.internal.entity.RoleChangeAudit;
import com.posadvance.platform.authorization.internal.entity.RolePermissionsAssignment;
import com.posadvance.platform.authorization.internal.enums.RoleStatus;
import com.posadvance.platform.authorization.internal.repository.audit.RoleAuditRepository;
import com.posadvance.platform.authorization.internal.repository.permission.PermissionRepository;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.authorization.internal.repository.role.MerchantRoleAssignmentRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.RoleScope;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.beans.factory.annotation.Value;

@Service
@RequiredArgsConstructor
public class BusinessRoleManagementService implements BusinessRoleWriteApi {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final BusinessRoleRepository roles;
    private final MerchantRoleAssignmentRepository merchantRoles;
    private final PermissionRepository permissions;
    private final RoleAuditRepository audits;
    private final RbacPolicy policy;
    private final MemberContextApi memberContext;
    private final MemberRoleImpactApi roleImpact;
    private final com.posadvance.platform.membership.api.working.MemberWorkingWriteApi workingWriter;
    private final NativeIdentityFenceApi identityFence;
    private final MerchantQueryApi merchants;
    private final MerchantStoreAssignmentApi bindings;
    private final StoreQueryApi stores;
    private final EntityManager entityManager;
    private final ObjectMapper mapper;
    private final GroupQueryApi groups;
    private final GroupWriteApi groupWriter;
    private final OrganizationBranchApi branches;
    private final GroupCapabilityApi capabilities;
    private final CustomerRoleVisibility visibility;

    @Value("${app.authorization.group-owner-role-code:}")
    private String groupOwnerRoleCode;

    private BusinessException invalid(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }

    private CurrentActorContext lockActor() {
        CurrentActorContext actor = actors.current();
        if (actor == null || actor.membershipId() == null || actor.subject() == null
                || (actor.merchantId() == null && actor.groupId() == null)) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        // Chuyển đổi Commit 1: MEMBER_ROLE_MANAGE hoặc ROLE_MANAGEMENT cũ,
        // cùng khóa và kiểm tra lại nhánh/membership trong transaction.
        var decision = authorization.lockAndAuthorize("MEMBER_ROLE_MANAGE", actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed()) {
            decision = authorization.lockAndAuthorize("ROLE_MANAGEMENT", actor.storeId(), actor.subject());
        }
        if (decision == null || !decision.isAllowed()
                || !actor.membershipId().equals(decision.membershipId())
                || !Objects.equals(actor.merchantId(), decision.merchantId())) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    /** Tín hiệu Owner thật: membershipType do provider phân giải (cùng
     *  semantics SecurityUtils/MemberContextApiImpl), không suy từ ROLE_MANAGEMENT. */
    private boolean isVerifiedOwner(CurrentActorContext actor) {
        return actor != null && ("MERCHANT_OWNER".equals(actor.membershipType())
                || "GROUP_OWNER".equals(actor.membershipType())
                || "BUSINESS_OWNER".equals(actor.membershipType()));
    }

    private String required(String value, String error) {
        if (value == null || value.isBlank()) throw invalid(error);
        return value.trim();
    }

    private String roleCode(String value) {
        String code = required(value, "ROLE_CODE_REQUIRED").toUpperCase(Locale.ROOT);
        if (groupOwnerRoleCode != null && !groupOwnerRoleCode.isBlank()
                && code.equalsIgnoreCase(groupOwnerRoleCode.trim())) {
            throw new BusinessException("OWNER_ROLE_SYSTEM_MANAGED", HttpStatus.FORBIDDEN);
        }
        if (code.length() > 255) throw invalid("ROLE_CODE_TOO_LONG");
        String normalized = code;
        while (normalized.startsWith("ROLE_") || normalized.startsWith("V2_")) {
            normalized = normalized.startsWith("ROLE_") ? normalized.substring(5) : normalized.substring(3);
        }
        if (List.of("OWNER", "MERCHANT_OWNER", "GROUP_OWNER", "BUSINESS_OWNER", "SYSTEM_ADMIN",
                "PLATFORM_ADMIN", "SUPER_ADMIN", "SUPERADMIN", "ADMIN").contains(normalized)) {
            throw new BusinessException("OWNER_ROLE_SYSTEM_MANAGED", HttpStatus.FORBIDDEN);
        }
        return code;
    }

    private List<Permissions> lockPermissions(List<PermissionRequest> requested, MembershipScope memberScope,
            RoleScope roleScope, boolean verifiedOwner) {
        return lockPermissions(requested, memberScope, roleScope, verifiedOwner, java.util.Set.of());
    }

    /**
     * existingIds: assignment đang active của Role khi cập nhật. Quyền đã
     * gán từ trước được bảo toàn nguyên trạng kể cả khi actor hiện tại
     * không cấp mới được (vd protected do Owner cấp, nay quản lý sửa tên
     * Role): không phải grant mới nên không qua canGrantPermission, nhưng
     * vẫn phải ACTIVE và không thuộc scope SYSTEM. Tập
     * quyền thay đổi vẫn bị chặn ở caller (ROLE_PERMISSION_COPY_REQUIRED)
     * nên đường này không mở rộng quyền âm thầm.
     */
    private List<Permissions> lockPermissions(List<PermissionRequest> requested, MembershipScope memberScope,
            RoleScope roleScope, boolean verifiedOwner, java.util.Set<String> existingIds) {
        if (requested == null || requested.isEmpty() || requested.size() > 200) {
            throw invalid("ROLE_PERMISSIONS_REQUIRED");
        }
        TreeSet<String> ids = new TreeSet<>();
        for (PermissionRequest item : requested) {
            if (item == null || !ids.add(required(item.getPermissionId(), "PERMISSION_ID_REQUIRED"))) {
                throw invalid("ROLE_PERMISSION_DUPLICATE");
            }
        }
        List<Permissions> selected = new ArrayList<>();
        for (String id : ids) {
            Permissions permission = permissions.lockById(id).orElseThrow(() -> invalid("PERMISSION_NOT_FOUND"));
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            // Assignment hiện hữu được bảo toàn nhưng không bypass kiểm tra
            // trạng thái/phạm vi (REVIEW-05): permission đã INACTIVE hoặc
            // scope SYSTEM không được giữ lại qua đường cập nhật Role.
            if (existingIds.contains(id)) {
                if (permission.getStatus() != RoleStatus.ACTIVE
                        || permission.getPermissionScope()
                                == com.posadvance.platform.authorization.api.permission.PermissionScope.SYSTEM) {
                    throw new BusinessException("ROLE_PERMISSION_NOT_DELEGABLE", HttpStatus.FORBIDDEN);
                }
                selected.add(permission);
                continue;
            }
            // Grant mới chỉ theo grant_classification (REVIEW-05): chưa phân
            // loại (null) bị chặn với mọi actor kể cả Owner, bất kể cột
            // delegable; SYSTEM/chưa phân loại scope cũng luôn bị chặn, kể
            // cả gọi API trực tiếp bỏ qua frontend.
            if (!policy.isClassifiedBusinessScope(permission.getPermissionScope())) {
                throw new BusinessException("ROLE_PERMISSION_NOT_DELEGABLE", HttpStatus.FORBIDDEN);
            }
            if (permission.getStatus() != RoleStatus.ACTIVE
                    || !policy.canGrantPermission(true, verifiedOwner, memberScope, roleScope,
                            permission.getPermissionScope(), permission.getDelegable(),
                            permission.getGrantClassification())) {
                throw new BusinessException("ROLE_PERMISSION_SCOPE_DENIED", HttpStatus.FORBIDDEN);
            }
            selected.add(permission);
        }
        return selected;
    }

    private PermissionsResponse permissionResponse(Permissions permission) {
        return PermissionsResponse.builder().permissionId(permission.getPermissionId()).code(permission.getCode())
                .resource(permission.getResource()).action(permission.getAction())
                .permissionScope(permission.getPermissionScope()).description(permission.getDescription())
                .status(permission.getStatus().name())
                .delegable(permission.getStatus() == RoleStatus.ACTIVE
                        && policy.isRedelegable(permission.getGrantClassification(),
                                permission.getDelegable(), permission.getPermissionScope()))
                .redelegable(permission.getStatus() == RoleStatus.ACTIVE
                        && policy.isRedelegable(permission.getGrantClassification(),
                                permission.getDelegable(), permission.getPermissionScope()))
                .systemOnly(permission.getPermissionScope()
                        == com.posadvance.platform.authorization.api.permission.PermissionScope.SYSTEM)
                .build();
    }

    private record RoleOwner(String scope, String id, String groupId) {}

    private RoleOwner roleOwner(CurrentActorContext actor) {
        if ("GROUP".equals(actor.membershipScope()) && actor.groupId() != null) {
            if (groups.findById(actor.groupId()).filter(group -> "ACTIVE".equals(group.status())).isEmpty()) {
                throw new BusinessException("ROLE_OWNER_SCOPE_DENIED", HttpStatus.FORBIDDEN);
            }
            return new RoleOwner("GROUP", actor.groupId(), actor.groupId());
        }
        if (!"MERCHANT".equals(actor.membershipScope()) && !"STORE".equals(actor.membershipScope())) {
            throw new BusinessException("ROLE_OWNER_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
        var branch = branches.findActiveMerchantBranch(actor.merchantId()).orElseThrow(() ->
                new BusinessException("ROLE_OWNER_SCOPE_DENIED", HttpStatus.FORBIDDEN));
        if (branch.groupId() != null) return new RoleOwner("GROUP", branch.groupId(), branch.groupId());
        return new RoleOwner("MERCHANT", actor.merchantId(), null);
    }

    private void lockOwnerGroup(String merchantId) {
        var branch = branches.findActiveMerchantBranch(merchantId).orElseThrow(() ->
                new BusinessException("ROLE_OWNER_SCOPE_DENIED", HttpStatus.FORBIDDEN));
        if (branch.groupId() != null && !"ACTIVE".equals(groups.lockById(branch.groupId()).status())) {
            throw new BusinessException("ROLE_OWNER_SCOPE_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    private void auditCreation(CurrentActorContext actor, BusinessRoles role, List<Permissions> selected) {
        try {
            List<String> permissionIds = selected.stream().map(Permissions::getPermissionId).toList();
            String after = mapper.writeValueAsString(Map.of("roleId", role.getRoleId(), "code", role.getCode(),
                    "scope", role.getRoleScope(), "permissions", permissionIds));
            audits.save(RoleChangeAudit.builder().merchantId(actor.merchantId())
                    .groupId("GROUP".equals(role.getOwnerScope()) ? role.getOwnerId() : null)
                    .actorMembershipId(actor.membershipId()).actorIdentityId(actor.subject()).actorKind("MEMBERSHIP")
                    .roleId(role.getRoleId()).action("ROLE_CREATE").beforeState("{}").afterState(after)
                    .correlationId(UUID.randomUUID().toString()).createdAt(Instant.now()).build());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("ROLE_AUDIT_SERIALIZATION_FAILED", ex);
        }
    }

    @Transactional
    public BusinessRolesResponse create(CreateBusinessRoleRequest request) {
        if (request == null) throw invalid("ROLE_REQUEST_REQUIRED");
        CurrentActorContext observed = actors.current();
        if (observed == null || (observed.merchantId() == null && observed.groupId() == null)) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        if (observed.merchantId() != null) merchants.lockActiveMerchant(observed.merchantId());
        if ("GROUP".equals(observed.membershipScope())) groups.lockById(observed.groupId());
        CurrentActorContext actor = lockActor();
        if (!Objects.equals(observed.merchantId(), actor.merchantId())) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        RoleOwner owner = roleOwner(actor);
        MembershipScope memberScope;
        RoleScope roleScope;
        try {
            memberScope = MembershipScope.valueOf(actor.membershipScope());
            roleScope = RoleScope.valueOf(required(request.getRoleScope(), "ROLE_SCOPE_REQUIRED"));
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw invalid("ROLE_SCOPE_INVALID");
        }
        if (roleScope != RoleScope.GROUP && roleScope != RoleScope.MERCHANT && roleScope != RoleScope.STORE) {
            throw invalid("ROLE_SCOPE_INVALID");
        }
        if (request.getOwnerDomain() != null && !Objects.equals(request.getOwnerDomain(), actor.membershipScope())) {
            throw new BusinessException("ROLE_OWNER_DOMAIN_DENIED", HttpStatus.FORBIDDEN);
        }
        String code = roleCode(request.getCode());
        String name = required(request.getName(), "ROLE_NAME_REQUIRED");
        String description = required(request.getDescription(), "ROLE_DESCRIPTION_REQUIRED");
        if (roles.existsByCode(code)) throw new BusinessException("ROLE_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        List<Permissions> selected = lockPermissions(request.getPermissionCodes(), memberScope, roleScope, isVerifiedOwner(actor));

        BusinessRoles role = roles.saveAndFlush(BusinessRoles.builder().code(code).name(name).description(description)
                .createdByDomain(actor.membershipScope()).roleScope(roleScope.name()).initialRole(false)
                .ownerScope(owner.scope()).ownerId(owner.id()).createdScope(actor.membershipScope())
                .createdSpaceId("STORE".equals(actor.membershipScope()) ? actor.storeId()
                        : ("GROUP".equals(actor.membershipScope()) ? actor.groupId() : actor.merchantId()))
                .createdByMember(actor.membershipId())
                .status(RoleStatus.ACTIVE.name()).build());
        for (Permissions permission : selected) {
            entityManager.persist(RolePermissionsAssignment.builder().roleId(role.getRoleId())
                    .permissionId(permission.getPermissionId()).createdBy(actor.membershipId()).active(true).build());
        }
        auditCreation(actor, role, selected);
        entityManager.flush();
        List<PermissionsResponse> responsePermissions = new ArrayList<>();
        for (Permissions permission : selected) responsePermissions.add(permissionResponse(permission));
        return BusinessRolesResponse.builder().merchantId(actor.merchantId()).roleId(role.getRoleId())
                .code(role.getCode()).name(role.getName()).description(role.getDescription())
                .roleScope(role.getRoleScope()).status(RoleStatus.ACTIVE).createdAt(role.getCreatedAt())
                .version(role.getVersion()).permissions(responsePermissions).build();
    }

    private String roleState(BusinessRoles role, List<String> permissionIds) {
        try {
            return mapper.writeValueAsString(Map.of("name", role.getName(), "description", role.getDescription(),
                    "permissions", permissionIds));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("ROLE_AUDIT_SERIALIZATION_FAILED", ex);
        }
    }

    @Transactional
    public BusinessRolesResponse update(String roleId, UpdateBusinessRoleRequest request) {
        if (request == null || request.getVersion() == null) throw invalid("ROLE_VERSION_REQUIRED");
        String id = required(roleId, "ROLE_ID_REQUIRED");
        CurrentActorContext actor = lockActor();
        RoleOwner owner = roleOwner(actor);
        if (memberContext.findOwnActiveRoleId(actor).filter(id::equals).isPresent()) {
            throw new BusinessException("OWN_ROLE_UPDATE_DENIED", HttpStatus.FORBIDDEN);
        }
        BusinessRoles role = roles.lockById(id)
                .orElseThrow(() -> new BusinessException("ROLE_NOT_FOUND", HttpStatus.NOT_FOUND));
        entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
        // Anti-enumeration dùng chung với luồng đọc: ngoài nhánh là 404,
        // nhìn thấy được nhưng bị cấm mới 403/409 ở các kiểm tra dưới.
        visibility.requireVisible(visibility.resolve(actor), role);
        if (role.isInitialRole()) {
            throw new BusinessException("SYSTEM_ROLE_COPY_REQUIRED", HttpStatus.CONFLICT);
        }
        if (("GROUP".equals(owner.scope()) && !"GROUP".equals(actor.membershipScope()))
                || !policy.validRoleOwner(false, role.getOwnerScope(), role.getOwnerId(),
                actor.merchantId(), owner.groupId())) {
            throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        if (!Objects.equals(role.getVersion(), request.getVersion())) {
            throw new BusinessException("ROLE_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        MembershipScope memberScope;
        RoleScope roleScope;
        try {
            memberScope = MembershipScope.valueOf(actor.membershipScope());
            roleScope = RoleScope.valueOf(role.getRoleScope());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        List<RolePermissionsAssignment> links = permissions.findLinksForRole(id);
        List<String> beforeIds = new ArrayList<>();
        for (RolePermissionsAssignment observed : links) {
            RolePermissionsAssignment link = permissions.lockRolePermission(id, observed.getPermissionId())
                    .orElseThrow(() -> new BusinessException("ROLE_PERMISSION_CONFLICT", HttpStatus.CONFLICT));
            entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
            if (link.isActive()) beforeIds.add(link.getPermissionId());
        }
        List<Permissions> selected = lockPermissions(request.getPermissionCodes(), memberScope, roleScope,
                isVerifiedOwner(actor), new java.util.HashSet<>(beforeIds));
        String before = roleState(role, beforeIds);
        java.util.Set<String> wanted = new java.util.HashSet<>();
        for (Permissions permission : selected) wanted.add(permission.getPermissionId());
        if (!wanted.equals(new java.util.HashSet<>(beforeIds))) {
            // Role đã phát hành không được thay đổi tập quyền tại chỗ.
            throw new BusinessException("ROLE_PERMISSION_COPY_REQUIRED", HttpStatus.CONFLICT);
        }
        role.setName(required(request.getName(), "ROLE_NAME_REQUIRED"));
        role.setDescription(required(request.getDescription(), "ROLE_DESCRIPTION_REQUIRED"));
        // Thay đổi liên kết Permission cũng phải thay đổi version của Role.
        entityManager.lock(role, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        List<String> afterIds = new ArrayList<>();
        for (Permissions permission : selected) afterIds.add(permission.getPermissionId());
        audits.save(RoleChangeAudit.builder().merchantId(actor.merchantId())
                .groupId("GROUP".equals(role.getOwnerScope()) ? role.getOwnerId() : null)
                .actorMembershipId(actor.membershipId()).actorIdentityId(actor.subject()).actorKind("MEMBERSHIP")
                .roleId(id).action("ROLE_UPDATE").beforeState(before).afterState(roleState(role, afterIds))
                .correlationId(UUID.randomUUID().toString()).createdAt(Instant.now()).build());
        entityManager.flush();
        List<PermissionsResponse> responsePermissions = new ArrayList<>();
        for (Permissions permission : selected) responsePermissions.add(permissionResponse(permission));
        return BusinessRolesResponse.builder().merchantId(actor.merchantId()).roleId(id)
                .code(role.getCode()).name(role.getName()).description(role.getDescription())
                .roleScope(role.getRoleScope()).status(RoleStatus.valueOf(role.getStatus()))
                .createdAt(role.getCreatedAt()).version(role.getVersion()).permissions(responsePermissions).build();
    }

    @Override
    @Transactional
    public BusinessRolesResponse createBusinessRole(CreateBusinessRoleRequest request, String merchantId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || !Objects.equals(actor.merchantId(), merchantId)) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        return create(request);
    }

    @Override
    @Transactional
    public BusinessRolesResponse updateBusinessRole(String merchantId, String roleId, UpdateBusinessRoleRequest request) {
        CurrentActorContext actor = actors.current();
        if (actor == null || !Objects.equals(actor.merchantId(), merchantId)) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        BusinessRoles observed = roles.findById(required(roleId, "ROLE_ID_REQUIRED"))
                .orElseThrow(() -> new BusinessException("ROLE_NOT_FOUND", HttpStatus.NOT_FOUND));
        // Role nguồn/đích ngoài nhánh WorkingContext: 404 như luồng đọc,
        // không lộ tồn tại qua khác biệt 403/409 của nhánh sao chép.
        visibility.requireVisible(visibility.resolve(actor), observed);
        if (observed.isInitialRole() || permissionSetChanged(observed.getRoleId(), request)) {
            return copyRole(observed.getRoleId(), request, actor);
        }
        return update(roleId, request);
    }

    private boolean permissionSetChanged(String roleId, UpdateBusinessRoleRequest request) {
        if (request == null || request.getPermissionCodes() == null) throw invalid("ROLE_PERMISSIONS_REQUIRED");
        java.util.Set<String> requested = new java.util.HashSet<>();
        for (PermissionRequest item : request.getPermissionCodes()) {
            if (item == null || !requested.add(required(item.getPermissionId(), "PERMISSION_ID_REQUIRED"))) {
                throw invalid("ROLE_PERMISSION_DUPLICATE");
            }
        }
        java.util.Set<String> current = new java.util.HashSet<>();
        for (RolePermissionsAssignment link : permissions.findLinksForRole(roleId)) {
            if (link.isActive()) current.add(link.getPermissionId());
        }
        return !current.equals(requested);
    }

    private void auditTemplateCopy(CurrentActorContext actor, String sourceRoleId, String copyRoleId, int memberCount) {
        try {
            String after = mapper.writeValueAsString(Map.of("sourceRoleId", sourceRoleId,
                    "copyRoleId", copyRoleId, "memberCount", memberCount));
            audits.save(RoleChangeAudit.builder().merchantId(actor.merchantId()).groupId(actor.groupId()).actorMembershipId(actor.membershipId())
                    .actorIdentityId(actor.subject()).actorKind("MEMBERSHIP").roleId(copyRoleId)
                    .action("ROLE_TEMPLATE_COPIED").beforeState("{}").afterState(after)
                    .correlationId(UUID.randomUUID().toString()).createdAt(Instant.now()).build());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("ROLE_AUDIT_SERIALIZATION_FAILED", ex);
        }
    }

    private BusinessRolesResponse copyRole(String roleId, UpdateBusinessRoleRequest request, CurrentActorContext observedActor) {
        if (request == null || request.getVersion() == null) throw invalid("ROLE_VERSION_REQUIRED");
        return identityFence.withinUsers(List.of(observedActor.subject()), () -> {
            if (observedActor.merchantId() != null) {
                merchants.lockActiveMerchant(observedActor.merchantId());
                lockOwnerGroup(observedActor.merchantId());
            } else if (observedActor.groupId() != null) {
                groups.lockById(observedActor.groupId());
            } else {
                throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
            }
            TreeSet<String> storeIds = new TreeSet<>();
            if (observedActor.storeId() != null) storeIds.add(observedActor.storeId());
            for (String storeId : storeIds) stores.lockActiveStore(storeId);
            for (String storeId : storeIds) bindings.lockActiveBinding(observedActor.merchantId(), storeId);
            CurrentActorContext actor = lockActor();
            RoleOwner owner = roleOwner(actor);
            if (!Objects.equals(actor.membershipId(), observedActor.membershipId())
                    || !Objects.equals(actor.merchantId(), observedActor.merchantId())) {
                throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
            }
            if (memberContext.findOwnActiveRoleId(actor).filter(roleId::equals).isPresent()) {
                throw new BusinessException("OWN_ROLE_UPDATE_DENIED", HttpStatus.FORBIDDEN);
            }
            BusinessRoles template = roles.lockById(roleId)
                    .orElseThrow(() -> new BusinessException("ROLE_NOT_FOUND", HttpStatus.NOT_FOUND));
            entityManager.refresh(template, LockModeType.PESSIMISTIC_WRITE);
            visibility.requireVisible(visibility.resolve(actor), template);
            if (!"ACTIVE".equals(template.getStatus())
                    || !Objects.equals(template.getVersion(), request.getVersion())) {
                throw new BusinessException("ROLE_VERSION_CONFLICT", HttpStatus.CONFLICT);
            }
            if (!policy.validRoleOwner(template.isInitialRole(), template.getOwnerScope(), template.getOwnerId(),
                    actor.merchantId(), owner.groupId())) {
                throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            roleCode(template.getCode());
            MembershipScope memberScope;
            RoleScope roleScope;
            try {
                memberScope = MembershipScope.valueOf(actor.membershipScope());
                roleScope = RoleScope.valueOf(template.getRoleScope());
            } catch (IllegalArgumentException | NullPointerException ex) {
                throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            if (roleScope != RoleScope.GROUP && roleScope != RoleScope.MERCHANT && roleScope != RoleScope.STORE) {
                throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            List<Permissions> selected = lockPermissions(request.getPermissionCodes(), memberScope, roleScope, isVerifiedOwner(actor));
            requireCapabilitiesForPresetCopy(actor, owner, selected);
            String name = required(request.getName(), "ROLE_NAME_REQUIRED");
            String description = required(request.getDescription(), "ROLE_DESCRIPTION_REQUIRED");
            String code = "CUSTOM_" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
            BusinessRoles copy = roles.saveAndFlush(BusinessRoles.builder().code(code).name(name)
                    .description(description).createdByDomain(actor.membershipScope()).roleScope(roleScope.name())
                    .sourceRoleId(template.getRoleId())
                    .ownerScope(owner.scope()).ownerId(owner.id()).createdScope(actor.membershipScope())
                    .createdSpaceId("STORE".equals(actor.membershipScope()) ? actor.storeId()
                            : ("GROUP".equals(actor.membershipScope()) ? actor.groupId() : actor.merchantId()))
                    .createdByMember(actor.membershipId())
                    .initialRole(false).status(RoleStatus.ACTIVE.name()).build());
            for (Permissions permission : selected) {
                entityManager.persist(RolePermissionsAssignment.builder().roleId(copy.getRoleId())
                        .permissionId(permission.getPermissionId()).createdBy(actor.membershipId()).active(true).build());
            }
            entityManager.flush();
            auditCreation(actor, copy, selected);
            auditTemplateCopy(actor, roleId, copy.getRoleId(), 0);
            entityManager.flush();
            List<PermissionsResponse> responsePermissions = new ArrayList<>();
            for (Permissions permission : selected) responsePermissions.add(permissionResponse(permission));
            return BusinessRolesResponse.builder().merchantId(actor.merchantId()).roleId(copy.getRoleId())
                    .code(copy.getCode()).name(copy.getName()).description(copy.getDescription())
                    .roleScope(copy.getRoleScope()).status(RoleStatus.ACTIVE).createdAt(copy.getCreatedAt())
                    .version(copy.getVersion()).permissions(responsePermissions).build();
        });
    }

    /**
     * Capability-aware preset copy (DEC-AUTH): quyền có requiredCapability
     * chỉ được sao chép khi capability đã được chọn cho Group/Merchant
     * (Selected cho phép chuẩn bị trước khi Effective; chưa chọn = chặn
     * fail-closed, không cấp quyền của module chưa bật). Backend vẫn
     * enforce capability tại endpoint nghiệp vụ khi thực thi.
     */
    private void requireCapabilitiesForPresetCopy(CurrentActorContext actor, RoleOwner owner,
            List<Permissions> selected) {
        java.util.Set<String> required = new java.util.TreeSet<>();
        for (Permissions permission : selected) {
            String capability = PermissionQueryApiImpl.requiredCapability(permission);
            if (capability != null) required.add(capability);
        }
        if (required.isEmpty()) return;
        String groupId = owner.groupId();
        String merchantId = actor.merchantId();
        if (groupId == null && merchantId != null) {
            groupId = branches.findActiveMerchantBranch(merchantId)
                    .map(branch -> branch.groupId()).orElse(null);
        }
        if (groupId == null) {
            throw new BusinessException("CAPABILITY_NOT_SELECTED", HttpStatus.FORBIDDEN);
        }
        for (String capability : required) {
            var state = capabilities.state(groupId, merchantId, actor.storeId(),
                    GroupCapabilityApi.Capability.valueOf(capability));
            if (state == null || (!state.selected() && !state.effective())) {
                throw new BusinessException("CAPABILITY_NOT_SELECTED:" + capability, HttpStatus.FORBIDDEN);
            }
        }
    }

    private BusinessRolesResponse statusResponse(BusinessRoles role, String merchantId) {
        return BusinessRolesResponse.builder().merchantId(merchantId).roleId(role.getRoleId())
                .code(role.getCode()).name(role.getName()).description(role.getDescription())
                .roleScope(role.getRoleScope()).status(RoleStatus.valueOf(role.getStatus()))
                .createdAt(role.getCreatedAt()).version(role.getVersion()).build();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void transferMerchantRolesToGroup(String merchantId, String groupId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || !actor.assignmentOwner() || !Objects.equals(merchantId, actor.merchantId())) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        merchants.lockActiveMerchant(merchantId);
        groupWriter.requireCreatedForOwnerUpgrade(groupId, merchantId, actor.subject());
        if (!"ACTIVE".equals(groups.lockById(groupId).status())
                || !merchants.findGroupId(merchantId).filter(groupId::equals).isPresent()) {
            throw new BusinessException("GROUP_BINDING_INVALID", HttpStatus.CONFLICT);
        }
        lockActor();
        var links = merchantRoles.findByMerchantIdOrderByRoleId(merchantId);
        var ownedRoles = roles.findByOwnerScopeAndOwnerIdOrderByRoleId("MERCHANT", merchantId);
        java.util.Set<String> ownedIds = new java.util.TreeSet<>();
        for (BusinessRoles role : ownedRoles) ownedIds.add(role.getRoleId());
        for (var link : links) {
            if ("ACTIVE".equals(link.getStatus()) && !ownedIds.contains(link.getRoleId())) {
                throw new BusinessException("ROLE_OWNER_RECONCILIATION_REQUIRED", HttpStatus.CONFLICT);
            }
        }
        for (String roleId : ownedIds) {
            BusinessRoles role = roles.lockById(roleId).orElseThrow(() ->
                    new BusinessException("ROLE_NOT_FOUND", HttpStatus.CONFLICT));
            entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
            if (role.isInitialRole() || !"MERCHANT".equals(role.getOwnerScope())
                    || !merchantId.equals(role.getOwnerId())) {
                throw new BusinessException("ROLE_OWNER_RECONCILIATION_REQUIRED", HttpStatus.CONFLICT);
            }
            role.setOwnerScope("GROUP");
            role.setOwnerId(groupId);
            audits.save(RoleChangeAudit.builder().merchantId(merchantId).actorMembershipId(actor.membershipId())
                    .actorIdentityId(actor.subject()).actorKind("MEMBERSHIP").roleId(roleId)
                    .action("ROLE_OWNER_TRANSFER").beforeState("{\"scope\":\"MERCHANT\"}")
                    .afterState("{\"scope\":\"GROUP\"}").correlationId(UUID.randomUUID().toString())
                    .createdAt(Instant.now()).build());
        }
        entityManager.flush();
    }

    @Override
    @Transactional
    public BusinessRolesResponse changeStatus(String roleId, Long expectedVersion, RoleStatus status, String replacementRoleId) {
        String id = required(roleId, "ROLE_ID_REQUIRED");
        if (expectedVersion == null) throw invalid("ROLE_VERSION_REQUIRED");
        if (status != RoleStatus.ACTIVE && status != RoleStatus.INACTIVE) throw invalid("ROLE_STATUS_INVALID");
        CurrentActorContext observedActor = actors.current();
        if (observedActor == null || observedActor.subject() == null) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        if (replacementRoleId != null && (status != RoleStatus.INACTIVE || replacementRoleId.isBlank()
                || id.equals(replacementRoleId.trim()))) throw invalid("ROLE_REPLACEMENT_INVALID");
        var uses = replacementRoleId == null ? List.<MemberRoleImpactApi.WorkingRoleUse>of()
                : roleImpact.currentWorkingRoleUses(id);
        var subjects = new TreeSet<String>();
        subjects.add(observedActor.subject());
        uses.forEach(use -> subjects.add(use.subject()));
        var preflight = authorization.author("MEMBER_ROLE_MANAGE", "ROLE", id, observedActor.storeId(), observedActor.subject());
        if (preflight == null || !preflight.isAllowed()) {
            preflight = authorization.author("ROLE_MANAGEMENT", "ROLE", id, observedActor.storeId(), observedActor.subject());
        }
        if (preflight == null || !preflight.isAllowed() || !Objects.equals(observedActor.membershipId(), preflight.membershipId())) {
            throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
        }
        // Anti-enumeration cho role đích và role thay thế, cùng quy tắc
        // luồng đọc: ngoài nhánh 404, nhìn thấy được nhưng không dùng làm
        // thay thế được 403. Kiểm tra ghi còn lại giữ nguyên trong fence.
        var context = visibility.resolve(observedActor);
        BusinessRoles target = visibility.requireVisible(context,
                roles.findById(id).orElseThrow(visibility::notFound));
        if (replacementRoleId != null) {
            BusinessRoles replacement = visibility.requireVisible(context,
                    roles.findById(replacementRoleId.trim()).orElseThrow(visibility::notFound));
            boolean protectedReplacement;
            try {
                roleCode(replacement.getCode());
                protectedReplacement = false;
            } catch (BusinessException ex) {
                protectedReplacement = true;
            }
            if (!"ACTIVE".equals(replacement.getStatus()) || protectedReplacement
                    || !Objects.equals(replacement.getRoleScope(), target.getRoleScope())) {
                throw new BusinessException("ROLE_REPLACEMENT_INVALID", HttpStatus.FORBIDDEN);
            }
        }
        return identityFence.withinUsers(List.copyOf(subjects), () -> {
            // All target branches must be locked before any membership or Role authorization lock.
            if (replacementRoleId != null && !uses.isEmpty()) {
                var pool = roleOwner(observedActor);
                var observed = roles.findById(id).orElseThrow(() -> invalid("ROLE_NOT_FOUND"));
                if (observed.isInitialRole() || !pool.scope().equals(observed.getOwnerScope())
                        || !pool.id().equals(observed.getOwnerId())
                        || !Objects.equals(expectedVersion, observed.getVersion())) {
                    throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
                }
                workingWriter.replaceRetiredRoles(uses.stream().map(MemberRoleImpactApi.WorkingRoleUse::workingId).toList(),
                        id, replacementRoleId.trim());
            }
            CurrentActorContext actor = lockActor();
            RoleOwner ownerPool = roleOwner(actor);
            if (!Objects.equals(actor.merchantId(), observedActor.merchantId())
                    || !Objects.equals(actor.groupId(), observedActor.groupId())
                    || memberContext.findOwnActiveRoleId(actor).filter(id::equals).isPresent()) {
                throw new BusinessException("ROLE_MANAGEMENT_DENIED", HttpStatus.FORBIDDEN);
            }
            BusinessRoles role = roles.lockById(id)
                    .orElseThrow(() -> new BusinessException("ROLE_NOT_FOUND", HttpStatus.NOT_FOUND));
            entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
            if (role.isInitialRole()) throw new BusinessException("SYSTEM_ROLE_IMMUTABLE", HttpStatus.FORBIDDEN);
            if (!ownerPool.scope().equals(role.getOwnerScope()) || !ownerPool.id().equals(role.getOwnerId())
                    || !ownerPool.scope().equals(actor.membershipScope())) {
                throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            if (!Objects.equals(role.getVersion(), expectedVersion)) {
                throw new BusinessException("ROLE_VERSION_CONFLICT", HttpStatus.CONFLICT);
            }
            if (!"ACTIVE".equals(role.getStatus()) && !"INACTIVE".equals(role.getStatus())) {
                throw new BusinessException("ROLE_STATUS_INVALID", HttpStatus.CONFLICT);
            }
            MembershipScope memberScope;
            RoleScope roleScope;
            try {
                memberScope = MembershipScope.valueOf(actor.membershipScope());
                roleScope = RoleScope.valueOf(role.getRoleScope());
            } catch (IllegalArgumentException | NullPointerException ex) {
                throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            var rolePermissionScope = com.posadvance.platform.authorization.api.permission.PermissionScope.valueOf(roleScope.name());
            if (!policy.canIncludePermissionInRole(true, memberScope, roleScope, rolePermissionScope)) {
                throw new BusinessException("ROLE_ACCESS_DENIED", HttpStatus.FORBIDDEN);
            }
            if (status.name().equals(role.getStatus())) return statusResponse(role, actor.merchantId());
            if (status == RoleStatus.INACTIVE) {
                if (roleImpact.countRetirementDependencies(id).hasAny()) {
                    throw new BusinessException("ROLE_RETIREMENT_REPLACEMENT_REQUIRED", HttpStatus.CONFLICT);
                }
            } else {
                if (!"INACTIVE".equals(role.getStatus())) throw invalid("ROLE_STATUS_INVALID");
                boolean usablePermission = false;
                for (RolePermissionsAssignment observed : permissions.findLinksForRole(id)) {
                    RolePermissionsAssignment link = permissions.lockRolePermission(id, observed.getPermissionId())
                            .orElseThrow(() -> new BusinessException("ROLE_PERMISSION_CONFLICT", HttpStatus.CONFLICT));
                    entityManager.refresh(link, LockModeType.PESSIMISTIC_WRITE);
                    Permissions permission = permissions.lockById(link.getPermissionId())
                            .orElseThrow(() -> new BusinessException("ROLE_PERMISSION_CONFLICT", HttpStatus.CONFLICT));
                    entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
                    if (link.isActive() && permission.getStatus() == RoleStatus.ACTIVE
                            && policy.isPermissionScopeAllowed(memberScope, roleScope, permission.getPermissionScope())) {
                        usablePermission = true;
                    }
                }
                if (!usablePermission) {
                    throw new BusinessException("ROLE_HAS_NO_ACTIVE_PERMISSION", HttpStatus.CONFLICT);
                }
            }
            String before = role.getStatus();
            role.setStatus(status.name());
            audits.save(RoleChangeAudit.builder().merchantId(actor.merchantId()).groupId(actor.groupId())
                    .actorMembershipId(actor.membershipId()).actorIdentityId(actor.subject()).actorKind("MEMBERSHIP")
                    .roleId(id).action("ROLE_STATUS_CHANGE")
                    .beforeState("{\"status\":\"" + before + "\"}")
                    .afterState("{\"status\":\"" + status.name() + "\"}")
                    .correlationId(UUID.randomUUID().toString()).createdAt(Instant.now()).build());
            entityManager.flush();
            return statusResponse(role, actor.merchantId());
        });
    }
}
