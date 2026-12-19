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
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.memberRole.MemberRoleImpactApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ghi role Customer theo WorkingContext (Commit 3, Option A stewardship).
 *
 * <p>Thứ tự khóa toàn cục cho mọi thao tác ghi, khớp AuthorizationFenceApi
 * và luồng working: identity fence (actor + holder) -&gt; branch
 * (Merchant tăng dần -&gt; Group tăng dần -&gt; Store tăng dần -&gt; binding)
 * -&gt; khóa/kiểm tra lại actor -&gt; role theo roleId tăng dần -&gt;
 * kiểm tra lại holder/dependency trong lock -&gt; link permission -&gt;
 * permission tăng dần -&gt; assignment -&gt; audit. Holder mới xuất hiện
 * ngoài fence khi ngừng dùng cho 409 để thử lại, không chuyển người của
 * nhánh khác và không để lời mời/gia hạn trỏ tới role INACTIVE.
 */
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

    private BusinessException denied(String code) {
        return new BusinessException(code, HttpStatus.FORBIDDEN);
    }

    private String required(String value, String error) {
        if (value == null || value.isBlank()) throw invalid(error);
        return value.trim();
    }

    /** Khóa và kiểm tra lại actor + quyền quản lý role trong transaction. */
    private CurrentActorContext lockActor() {
        CurrentActorContext actor = actors.current();
        if (actor == null || actor.membershipId() == null || actor.subject() == null
                || (actor.merchantId() == null && actor.groupId() == null)) {
            throw denied("ROLE_MANAGEMENT_DENIED");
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
            throw denied("ROLE_MANAGEMENT_DENIED");
        }
        return actor;
    }

    private OrganizationBranchApi.Branch actorBranch(CustomerRoleVisibility.Context context) {
        return new OrganizationBranchApi.Branch(context.groupId(), context.merchantId(), context.storeId());
    }

    /** Khóa branch theo thứ tự toàn cục: Merchant, Group, Store, binding. */
    private void lockBranches(Collection<OrganizationBranchApi.Branch> branchesToLock) {
        var merchantIds = new TreeSet<String>();
        var groupIds = new TreeSet<String>();
        var storeOwners = new TreeMap<String, String>();
        for (var branch : branchesToLock) {
            if (branch == null) continue;
            if (branch.merchantId() != null) merchantIds.add(branch.merchantId());
            if (branch.groupId() != null) groupIds.add(branch.groupId());
            if (branch.storeId() != null && branch.merchantId() != null) {
                storeOwners.put(branch.storeId(), branch.merchantId());
            }
        }
        for (String merchantId : merchantIds) merchants.lockActiveMerchant(merchantId);
        for (String groupId : groupIds) {
            if (!"ACTIVE".equals(groups.lockById(groupId).status())) {
                throw denied("ROLE_OWNER_SCOPE_DENIED");
            }
        }
        for (String storeId : storeOwners.keySet()) stores.lockActiveStore(storeId);
        storeOwners.forEach((storeId, merchantId) -> bindings.lockActiveBinding(merchantId, storeId));
    }

    private void requireSameContext(CustomerRoleVisibility.Context observed,
            CustomerRoleVisibility.Context locked) {
        if (!observed.type().equals(locked.type())
                || !Objects.equals(observed.contextId(), locked.contextId())
                || !Objects.equals(observed.poolScope(), locked.poolScope())
                || !Objects.equals(observed.poolId(), locked.poolId())
                || !Objects.equals(observed.groupId(), locked.groupId())) {
            throw denied("ROLE_MANAGEMENT_DENIED");
        }
    }

    private String roleCode(String value) {
        String code = required(value, "ROLE_CODE_REQUIRED").toUpperCase(Locale.ROOT);
        if (groupOwnerRoleCode != null && !groupOwnerRoleCode.isBlank()
                && code.equalsIgnoreCase(groupOwnerRoleCode.trim())) {
            throw denied("OWNER_ROLE_SYSTEM_MANAGED");
        }
        if (code.length() > 255) throw invalid("ROLE_CODE_TOO_LONG");
        String normalized = code;
        while (normalized.startsWith("ROLE_") || normalized.startsWith("V2_")) {
            normalized = normalized.startsWith("ROLE_") ? normalized.substring(5) : normalized.substring(3);
        }
        if (List.of("OWNER", "MERCHANT_OWNER", "GROUP_OWNER", "BUSINESS_OWNER", "SYSTEM_ADMIN",
                "PLATFORM_ADMIN", "SUPER_ADMIN", "SUPERADMIN", "ADMIN").contains(normalized)) {
            throw denied("OWNER_ROLE_SYSTEM_MANAGED");
        }
        return code;
    }

    private boolean isProtectedCode(String code) {
        try {
            roleCode(code);
            return false;
        } catch (BusinessException ex) {
            return true;
        }
    }

    private java.util.Set<String> requestedPermissionIds(List<PermissionRequest> requested) {
        if (requested == null || requested.isEmpty() || requested.size() > 200) {
            throw invalid("ROLE_PERMISSIONS_REQUIRED");
        }
        var ids = new TreeSet<String>();
        for (PermissionRequest item : requested) {
            if (item == null || !ids.add(required(item.getPermissionId(), "PERMISSION_ID_REQUIRED"))) {
                throw invalid("ROLE_PERMISSION_DUPLICATE");
            }
        }
        return ids;
    }

    /** Khóa permission theo id tăng dần, trả map theo id. */
    private Map<String, Permissions> lockPermissionEntities(Collection<String> ids) {
        var locked = new TreeMap<String, Permissions>();
        for (String id : new TreeSet<>(ids)) {
            Permissions permission = permissions.lockById(id)
                    .orElseThrow(() -> invalid("PERMISSION_NOT_FOUND"));
            entityManager.refresh(permission, LockModeType.PESSIMISTIC_WRITE);
            locked.put(id, permission);
        }
        return locked;
    }

    /**
     * Grant mới: chỉ REDELEGABLE, hoặc PROTECTED khi actor là Owner đã xác
     * minh của đúng tổ chức; SYSTEM_ONLY/SERVICE_ONLY/chưa phân loại và
     * permission INACTIVE luôn fail-closed.
     */
    private List<Permissions> lockNewPermissions(java.util.Set<String> ids, MembershipScope memberScope,
            RoleScope roleScope, boolean verifiedOwner) {
        if (ids.isEmpty()) throw invalid("ROLE_PERMISSIONS_REQUIRED");
        List<Permissions> selected = new ArrayList<>();
        for (Permissions permission : lockPermissionEntities(ids).values()) {
            if (!policy.isClassifiedBusinessScope(permission.getPermissionScope())) {
                throw denied("ROLE_PERMISSION_NOT_DELEGABLE");
            }
            if (permission.getStatus() != RoleStatus.ACTIVE
                    || !policy.canGrantPermission(true, verifiedOwner, memberScope, roleScope,
                            permission.getPermissionScope(), permission.getDelegable(),
                            permission.getGrantClassification())) {
                throw denied("ROLE_PERMISSION_SCOPE_DENIED");
            }
            selected.add(permission);
        }
        return selected;
    }

    /**
     * Capability của không gian sở hữu role trong context: permission thuộc
     * capability chưa chọn bị chặn, không tự bật capability. Merchant độc
     * lập không có Group nên không có capability nào được chọn, fail-closed
     * khớp API đọc Commit 2 và cổng sao chép hiện hành; muốn Merchant độc
     * lập chọn capability cần quyết định + nơi lưu riêng, không tự suy diễn.
     */
    private void requireCapabilities(CustomerRoleVisibility.Context context,
            Collection<Permissions> selected) {
        var requiredCapabilities = new TreeSet<String>();
        for (Permissions permission : selected) {
            String capability = PermissionQueryApiImpl.requiredCapability(permission);
            if (capability != null) requiredCapabilities.add(capability);
        }
        for (String capability : requiredCapabilities) {
            if (context.groupId() == null) {
                throw denied("CAPABILITY_NOT_SELECTED:" + capability);
            }
            var state = capabilities.state(context.groupId(), context.merchantId(), context.storeId(),
                    GroupCapabilityApi.Capability.valueOf(capability));
            if (state == null || (!state.selected() && !state.effective())) {
                throw denied("CAPABILITY_NOT_SELECTED:" + capability);
            }
        }
    }

    private PermissionsResponse permissionResponse(Permissions permission) {
        return PermissionsResponse.builder().permissionId(permission.getPermissionId()).code(permission.getCode())
                .resource(permission.getResource()).action(permission.getAction())
                .permissionScope(permission.getPermissionScope()).description(permission.getDescription())
                .status(permission.getStatus().name())
                .grantClassification(permission.getGrantClassification())
                .requiredCapability(PermissionQueryApiImpl.requiredCapability(permission))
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

    private Map<String, Object> contextState(CustomerRoleVisibility.Context context) {
        var state = new LinkedHashMap<String, Object>();
        state.put("contextType", context.type());
        state.put("contextId", context.contextId());
        state.put("poolScope", context.poolScope());
        state.put("poolId", context.poolId());
        state.put("groupId", context.groupId());
        state.put("merchantId", context.merchantId());
        state.put("storeId", context.storeId());
        return state;
    }

    private void audit(CurrentActorContext actor, CustomerRoleVisibility.Context context, String roleId,
            String action, Map<String, Object> before, Map<String, Object> after) {
        try {
            var beforeState = new LinkedHashMap<String, Object>(contextState(context));
            beforeState.putAll(before);
            var afterState = new LinkedHashMap<String, Object>(contextState(context));
            afterState.putAll(after);
            audits.save(RoleChangeAudit.builder().merchantId(context.merchantId())
                    .groupId(context.groupId())
                    .actorMembershipId(actor.membershipId()).actorIdentityId(actor.subject())
                    .actorKind("MEMBERSHIP").roleId(roleId).action(action)
                    .beforeState(mapper.writeValueAsString(beforeState))
                    .afterState(mapper.writeValueAsString(afterState))
                    .correlationId(UUID.randomUUID().toString()).createdAt(Instant.now()).build());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("ROLE_AUDIT_SERIALIZATION_FAILED", ex);
        }
    }

    private BusinessRolesResponse roleResponse(BusinessRoles role, CustomerRoleVisibility.Context context,
            List<Permissions> selected, boolean updatedInPlace, boolean copiedToNewRole) {
        return BusinessRolesResponse.builder()
                .merchantId(context.merchantId()).roleId(role.getRoleId())
                .code(role.getCode()).name(role.getName()).description(role.getDescription())
                .roleScope(role.getRoleScope()).status(RoleStatus.valueOf(role.getStatus()))
                .createdAt(role.getCreatedAt()).version(role.getVersion())
                .sourceKind(visibility.sourceKind(role))
                .ownerScope(role.getOwnerScope()).ownerId(role.getOwnerId())
                .createdScope(role.getCreatedScope()).createdSpaceId(role.getCreatedSpaceId())
                .sourceRoleId(role.getSourceRoleId())
                .updatedInPlace(updatedInPlace).copiedToNewRole(copiedToNewRole)
                .permissions(selected.stream().map(this::permissionResponse).toList())
                .build();
    }

    /** Lưu role + link; va unique mã lúc flush vẫn là 409, không phải 500. */
    private BusinessRoles saveRoleWithLinks(BusinessRoles role, List<Permissions> selected,
            String actorMembershipId) {
        try {
            BusinessRoles saved = roles.saveAndFlush(role);
            for (Permissions permission : selected) {
                entityManager.persist(RolePermissionsAssignment.builder().roleId(saved.getRoleId())
                        .permissionId(permission.getPermissionId()).createdBy(actorMembershipId)
                        .active(true).build());
            }
            entityManager.flush();
            return saved;
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("ROLE_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
    }

    @Transactional
    public BusinessRolesResponse create(CreateBusinessRoleRequest request) {
        if (request == null) throw invalid("ROLE_REQUEST_REQUIRED");
        CurrentActorContext observed = actors.current();
        if (observed == null || observed.subject() == null) throw denied("ROLE_MANAGEMENT_DENIED");
        var observedContext = visibility.resolve(observed);
        return identityFence.withinUsers(List.of(observed.subject()), () -> {
            lockBranches(List.of(actorBranch(observedContext)));
            CurrentActorContext actor = lockActor();
            var context = visibility.resolve(actor);
            requireSameContext(observedContext, context);
            RoleScope roleScope;
            try {
                roleScope = RoleScope.valueOf(required(request.getRoleScope(), "ROLE_SCOPE_REQUIRED"));
            } catch (IllegalArgumentException ex) {
                throw invalid("ROLE_SCOPE_INVALID");
            }
            if (!List.of(RoleScope.GROUP, RoleScope.MERCHANT, RoleScope.STORE).contains(roleScope)
                    || !context.visibleRoleScopes().contains(roleScope.name())) {
                throw denied("ROLE_SCOPE_NOT_ALLOWED_IN_CONTEXT");
            }
            if (request.getOwnerDomain() != null
                    && !Objects.equals(request.getOwnerDomain(), context.type())) {
                throw denied("ROLE_OWNER_DOMAIN_DENIED");
            }
            String code = roleCode(request.getCode());
            String name = required(request.getName(), "ROLE_NAME_REQUIRED");
            String description = required(request.getDescription(), "ROLE_DESCRIPTION_REQUIRED");
            if (roles.existsByCode(code)) {
                throw new BusinessException("ROLE_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
            }
            MembershipScope memberScope = MembershipScope.valueOf(context.type());
            List<Permissions> selected = lockNewPermissions(requestedPermissionIds(request.getPermissionCodes()),
                    memberScope, roleScope, visibility.isVerifiedOwner(actor, context));
            requireCapabilities(context, selected);
            // Stewardship ghi theo WorkingContext đang chọn, không theo
            // membershipScope suy diễn: cấp dưới tự quản role mình tạo.
            BusinessRoles role = saveRoleWithLinks(BusinessRoles.builder().code(code).name(name)
                    .description(description).createdByDomain(context.type()).roleScope(roleScope.name())
                    .initialRole(false).ownerScope(context.poolScope()).ownerId(context.poolId())
                    .createdScope(context.type()).createdSpaceId(context.contextId())
                    .createdByMember(actor.membershipId()).status(RoleStatus.ACTIVE.name()).build(),
                    selected, actor.membershipId());
            audit(actor, context, role.getRoleId(), "ROLE_CREATE", Map.of(),
                    Map.of("roleId", role.getRoleId(), "code", role.getCode(), "scope", role.getRoleScope(),
                            "createdScope", context.type(), "createdSpaceId", context.contextId(),
                            "permissions", selected.stream().map(Permissions::getPermissionId).toList()));
            entityManager.flush();
            return roleResponse(role, context, selected, false, false);
        });
    }

    @Override
    @Transactional
    public BusinessRolesResponse createBusinessRole(CreateBusinessRoleRequest request, String merchantId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || !Objects.equals(actor.merchantId(), merchantId)) {
            throw denied("ROLE_MANAGEMENT_DENIED");
        }
        return create(request);
    }

    /**
     * PUT một đường duy nhất dưới khóa: expectedVersion kiểm tra sau khi
     * khóa role. Tập permission không đổi (sau khi bảo toàn link INACTIVE/
     * PROTECTED/capability chưa chọn mà form không nạp) thì sửa metadata
     * tại chỗ theo stewardship; tập permission đổi hoặc role mẫu thì tạo
     * bản sao CUSTOM_&lt;UUID&gt; thuộc stewardship của context, role cũ bất
     * biến và member không tự chuyển.
     */
    @Override
    @Transactional
    public BusinessRolesResponse updateBusinessRole(String merchantId, String roleId,
            UpdateBusinessRoleRequest request) {
        if (request == null || request.getVersion() == null) throw invalid("ROLE_VERSION_REQUIRED");
        String id = required(roleId, "ROLE_ID_REQUIRED");
        CurrentActorContext observed = actors.current();
        if (observed == null || observed.subject() == null
                || !Objects.equals(observed.merchantId(), merchantId)) {
            throw denied("ROLE_MANAGEMENT_DENIED");
        }
        var observedContext = visibility.resolve(observed);
        // Anti-enumeration trước fence như luồng đọc: ngoài nhánh là 404.
        visibility.requireVisible(observedContext,
                roles.findById(id).orElseThrow(visibility::notFound));
        var requestedIds = requestedPermissionIds(request.getPermissionCodes());
        String name = required(request.getName(), "ROLE_NAME_REQUIRED");
        String description = required(request.getDescription(), "ROLE_DESCRIPTION_REQUIRED");
        return identityFence.withinUsers(List.of(observed.subject()), () -> {
            lockBranches(List.of(actorBranch(observedContext)));
            CurrentActorContext actor = lockActor();
            var context = visibility.resolve(actor);
            requireSameContext(observedContext, context);
            if (memberContext.findOwnActiveRoleId(actor).filter(id::equals).isPresent()) {
                throw denied("OWN_ROLE_UPDATE_DENIED");
            }
            BusinessRoles role = roles.lockById(id).orElseThrow(visibility::notFound);
            entityManager.refresh(role, LockModeType.PESSIMISTIC_WRITE);
            visibility.requireVisible(context, role);
            if (isProtectedCode(role.getCode())) throw denied("OWNER_ROLE_SYSTEM_MANAGED");
            if (!Objects.equals(role.getVersion(), request.getVersion())) {
                throw new BusinessException("ROLE_VERSION_CONFLICT", HttpStatus.CONFLICT);
            }
            MembershipScope memberScope = MembershipScope.valueOf(context.type());
            RoleScope roleScope = RoleScope.valueOf(role.getRoleScope());
            boolean verifiedOwner = visibility.isVerifiedOwner(actor, context);

            // Khóa link rồi permission tăng dần; phân loại link hiện hữu
            // thành phần sửa được và phần bảo toàn nguyên trạng.
            var links = new TreeMap<String, RolePermissionsAssignment>();
            for (RolePermissionsAssignment link : permissions.findLinksForRole(id)) {
                var locked = permissions.lockRolePermission(id, link.getPermissionId())
                        .orElseThrow(() -> new BusinessException("ROLE_PERMISSION_CONFLICT",
                                HttpStatus.CONFLICT));
                entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
                links.put(locked.getPermissionId(), locked);
            }
            var unionIds = new TreeSet<>(links.keySet());
            unionIds.addAll(requestedIds);
            Map<String, Permissions> lockedPermissions = lockPermissionEntities(unionIds);
            var selectedCapabilities = capabilities.selectedCapabilities(context.groupId()).stream()
                    .map(GroupCapabilityApi.Capability::name)
                    .collect(java.util.stream.Collectors.toSet());
            var existingActive = new TreeSet<String>();
            var preserved = new TreeSet<String>();
            for (var link : links.values()) {
                if (!link.isActive()) continue;
                existingActive.add(link.getPermissionId());
                Permissions permission = lockedPermissions.get(link.getPermissionId());
                String capability = PermissionQueryApiImpl.requiredCapability(permission);
                boolean grantableNow = permission.getStatus() == RoleStatus.ACTIVE
                        && policy.isPermissionScopeAllowed(memberScope, roleScope,
                                permission.getPermissionScope())
                        && policy.isGrantableForActor(permission.getGrantClassification(),
                                permission.getDelegable(), permission.getPermissionScope(), verifiedOwner)
                        && (capability == null || selectedCapabilities.contains(capability));
                // INACTIVE/PROTECTED ngoài trần/capability chưa chọn: giữ
                // nguyên link, form bỏ qua không bị coi là đổi tập quyền và
                // không âm thầm gỡ quyền khi sửa metadata.
                if (!grantableNow) preserved.add(link.getPermissionId());
            }
            var editableExisting = new TreeSet<>(existingActive);
            editableExisting.removeAll(preserved);
            var requestedEditable = new TreeSet<>(requestedIds);
            requestedEditable.removeAll(preserved);
            boolean template = visibility.isSystemTemplate(role);

            if (!template && requestedEditable.equals(editableExisting)) {
                if (!visibility.hasStewardship(context, role)) {
                    throw denied("ROLE_STEWARDSHIP_DENIED");
                }
                var before = new LinkedHashMap<String, Object>();
                before.put("name", role.getName());
                before.put("description", role.getDescription());
                before.put("permissions", List.copyOf(existingActive));
                role.setName(name);
                role.setDescription(description);
                entityManager.lock(role, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
                var after = new LinkedHashMap<String, Object>();
                after.put("name", role.getName());
                after.put("description", role.getDescription());
                after.put("permissions", List.copyOf(existingActive));
                after.put("preservedPermissionIds", List.copyOf(preserved));
                audit(actor, context, id, "ROLE_UPDATE", before, after);
                entityManager.flush();
                List<Permissions> current = existingActive.stream().map(lockedPermissions::get).toList();
                return roleResponse(role, context, current, true, false);
            }

            // Sao chép: role mẫu luôn sao chép; role tổ chức đổi tập quyền
            // cũng sao chép kể cả khi actor không có stewardship trên role
            // dùng chung (bản sao thuộc context của actor).
            if (!RoleStatus.ACTIVE.name().equals(role.getStatus())) {
                throw new BusinessException("ROLE_NOT_ACTIVE", HttpStatus.CONFLICT);
            }
            List<Permissions> selected = lockNewPermissions(requestedEditable, memberScope, roleScope,
                    verifiedOwner);
            requireCapabilities(context, selected);
            String code = "CUSTOM_" + UUID.randomUUID().toString().replace("-", "")
                    .toUpperCase(Locale.ROOT);
            BusinessRoles copy = saveRoleWithLinks(BusinessRoles.builder().code(code).name(name)
                    .description(description).createdByDomain(context.type()).roleScope(roleScope.name())
                    .sourceRoleId(role.getRoleId())
                    .ownerScope(context.poolScope()).ownerId(context.poolId())
                    .createdScope(context.type()).createdSpaceId(context.contextId())
                    .createdByMember(actor.membershipId()).initialRole(false)
                    .status(RoleStatus.ACTIVE.name()).build(), selected, actor.membershipId());
            audit(actor, context, copy.getRoleId(), "ROLE_CREATE", Map.of(),
                    Map.of("roleId", copy.getRoleId(), "code", copy.getCode(), "scope", copy.getRoleScope(),
                            "sourceRoleId", role.getRoleId(),
                            "createdScope", context.type(), "createdSpaceId", context.contextId(),
                            "permissions", selected.stream().map(Permissions::getPermissionId).toList()));
            audit(actor, context, copy.getRoleId(),
                    template ? "ROLE_TEMPLATE_COPIED" : "ROLE_COPIED", Map.of(),
                    Map.of("sourceRoleId", role.getRoleId(), "copyRoleId", copy.getRoleId(),
                            "memberCount", 0, "preservedPermissionIds", List.copyOf(preserved)));
            entityManager.flush();
            return roleResponse(copy, context, selected, false, true);
        });
    }

    /** Khóa link + permission của một role, trả permission theo id. */
    private Map<String, Permissions> lockRolePermissions(String roleId) {
        var linkIds = new TreeSet<String>();
        var activeIds = new TreeSet<String>();
        for (RolePermissionsAssignment link : permissions.findLinksForRole(roleId)) {
            var locked = permissions.lockRolePermission(roleId, link.getPermissionId())
                    .orElseThrow(() -> new BusinessException("ROLE_PERMISSION_CONFLICT",
                            HttpStatus.CONFLICT));
            entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
            linkIds.add(locked.getPermissionId());
            if (locked.isActive()) activeIds.add(locked.getPermissionId());
        }
        Map<String, Permissions> locked = lockPermissionEntities(linkIds);
        locked.keySet().retainAll(activeIds);
        return locked;
    }

    /**
     * Trần cấp quyền + capability cho role có sẵn (kích hoạt lại, role thay
     * thế): mọi permission ACTIVE đang gắn và đúng scope phải cấp được cho
     * actor; link permission INACTIVE được bảo toàn, không chặn và không
     * tính là quyền dùng được.
     */
    private void requireRoleGrantCeiling(CurrentActorContext actor,
            CustomerRoleVisibility.Context context, BusinessRoles role) {
        MembershipScope memberScope = MembershipScope.valueOf(context.type());
        RoleScope roleScope = RoleScope.valueOf(role.getRoleScope());
        boolean verifiedOwner = visibility.isVerifiedOwner(actor, context);
        List<Permissions> usable = new ArrayList<>();
        for (Permissions permission : lockRolePermissions(role.getRoleId()).values()) {
            if (permission.getStatus() != RoleStatus.ACTIVE
                    || !policy.isPermissionScopeAllowed(memberScope, roleScope,
                            permission.getPermissionScope())) {
                continue;
            }
            if (!policy.isGrantableForActor(permission.getGrantClassification(),
                    permission.getDelegable(), permission.getPermissionScope(), verifiedOwner)) {
                throw new BusinessException("ROLE_PERMISSION_NOT_DELEGABLE", HttpStatus.FORBIDDEN,
                        "ROLE_PERMISSION_NOT_DELEGABLE",
                        Map.of("permissionCode", String.valueOf(permission.getCode()),
                                "grantClassification",
                                String.valueOf(permission.getGrantClassification())));
            }
            usable.add(permission);
        }
        if (usable.isEmpty()) {
            throw new BusinessException("ROLE_HAS_NO_ACTIVE_PERMISSION", HttpStatus.CONFLICT);
        }
        requireCapabilities(context, usable);
    }

    private OrganizationBranchApi.Branch holderBranch(MemberRoleImpactApi.WorkingRoleUse use) {
        return switch (use.workingScope() == null ? "" : use.workingScope()) {
            case "GROUP" -> new OrganizationBranchApi.Branch(use.workingSpaceId(), null, null);
            case "MERCHANT" -> branches.findActiveMerchantBranch(use.workingSpaceId()).orElse(null);
            case "STORE" -> branches.findActiveStoreBranch(use.workingSpaceId()).orElse(null);
            default -> null;
        };
    }

    private boolean holderInContext(CustomerRoleVisibility.Context context,
            MemberRoleImpactApi.WorkingRoleUse use, OrganizationBranchApi.Branch branch) {
        if (branch == null) return false;
        return switch (context.type()) {
            case "GROUP" -> Objects.equals(context.groupId(), branch.groupId());
            case "MERCHANT", "BUSINESS" -> Objects.equals(context.merchantId(), branch.merchantId());
            case "STORE" -> "STORE".equals(use.workingScope())
                    && Objects.equals(context.storeId(), use.workingSpaceId());
            default -> false;
        };
    }

    private Map<String, Object> dependencyBreakdown(MemberRoleImpactApi.Dependencies deps,
            long outsideContextWorking) {
        var breakdown = new LinkedHashMap<String, Object>();
        breakdown.put("working", deps.working());
        breakdown.put("invitations", deps.invitations());
        breakdown.put("renewals", deps.renewals());
        breakdown.put("legacyLinks", deps.legacyLinks());
        breakdown.put("outsideContextWorking", outsideContextWorking);
        return breakdown;
    }

    @Override
    @Transactional
    public BusinessRolesResponse changeStatus(String roleId, Long expectedVersion, RoleStatus status,
            String replacementRoleId) {
        String id = required(roleId, "ROLE_ID_REQUIRED");
        if (expectedVersion == null) throw invalid("ROLE_VERSION_REQUIRED");
        if (status != RoleStatus.ACTIVE && status != RoleStatus.INACTIVE) throw invalid("ROLE_STATUS_INVALID");
        String replacementId = replacementRoleId == null ? null : replacementRoleId.trim();
        if (replacementId != null && (status != RoleStatus.INACTIVE || replacementId.isBlank()
                || id.equals(replacementId))) {
            throw invalid("ROLE_REPLACEMENT_INVALID");
        }
        CurrentActorContext observed = actors.current();
        if (observed == null || observed.subject() == null) throw denied("ROLE_MANAGEMENT_DENIED");
        var observedContext = visibility.resolve(observed);
        visibility.requireVisible(observedContext,
                roles.findById(id).orElseThrow(visibility::notFound));
        if (replacementId != null) {
            visibility.requireVisible(observedContext,
                    roles.findById(replacementId).orElseThrow(visibility::notFound));
        }
        // Holder quan sát trước fence để khóa identity toàn bộ; kiểm tra
        // lại trong lock, holder mới ngoài fence cho 409 thử lại.
        List<MemberRoleImpactApi.WorkingRoleUse> observedUses = status == RoleStatus.INACTIVE
                ? roleImpact.currentWorkingRoleUses(id) : List.of();
        var subjects = new TreeSet<String>();
        subjects.add(observed.subject());
        observedUses.forEach(use -> subjects.add(use.subject()));
        return identityFence.withinUsers(List.copyOf(subjects), () -> {
            var branchesToLock = new ArrayList<OrganizationBranchApi.Branch>();
            branchesToLock.add(actorBranch(observedContext));
            observedUses.forEach(use -> branchesToLock.add(holderBranch(use)));
            lockBranches(branchesToLock);
            CurrentActorContext actor = lockActor();
            var context = visibility.resolve(actor);
            requireSameContext(observedContext, context);
            if (memberContext.findOwnActiveRoleId(actor).filter(id::equals).isPresent()) {
                throw denied("ROLE_MANAGEMENT_DENIED");
            }
            // Khóa role nguồn + thay thế theo roleId tăng dần.
            var roleIds = new TreeSet<String>();
            roleIds.add(id);
            if (replacementId != null) roleIds.add(replacementId);
            var lockedRoles = new TreeMap<String, BusinessRoles>();
            for (String lockedId : roleIds) {
                BusinessRoles locked = roles.lockById(lockedId).orElseThrow(visibility::notFound);
                entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
                lockedRoles.put(lockedId, locked);
            }
            BusinessRoles role = lockedRoles.get(id);
            visibility.requireVisible(context, role);
            if (role.isInitialRole()) throw denied("SYSTEM_ROLE_IMMUTABLE");
            if (isProtectedCode(role.getCode())) throw denied("OWNER_ROLE_SYSTEM_MANAGED");
            if (!visibility.hasStewardship(context, role)) throw denied("ROLE_STEWARDSHIP_DENIED");
            if (!Objects.equals(role.getVersion(), expectedVersion)) {
                throw new BusinessException("ROLE_VERSION_CONFLICT", HttpStatus.CONFLICT);
            }
            if (!RoleStatus.ACTIVE.name().equals(role.getStatus())
                    && !RoleStatus.INACTIVE.name().equals(role.getStatus())) {
                throw new BusinessException("ROLE_STATUS_INVALID", HttpStatus.CONFLICT);
            }
            if (status.name().equals(role.getStatus())) {
                return roleResponse(role, context, List.of(), false, false);
            }
            String before = role.getStatus();
            long moved = 0;
            if (status == RoleStatus.INACTIVE) {
                var deps = roleImpact.countRetirementDependencies(id);
                List<MemberRoleImpactApi.WorkingRoleUse> uses = roleImpact.currentWorkingRoleUses(id);
                var observedIds = observedUses.stream()
                        .map(MemberRoleImpactApi.WorkingRoleUse::workingId)
                        .collect(java.util.stream.Collectors.toSet());
                var currentIds = uses.stream().map(MemberRoleImpactApi.WorkingRoleUse::workingId)
                        .collect(java.util.stream.Collectors.toSet());
                long outside = uses.stream()
                        .filter(use -> !holderInContext(context, use, holderBranch(use))).count();
                var breakdown = dependencyBreakdown(deps, outside);
                if (!observedIds.equals(currentIds)) {
                    throw new BusinessException("ROLE_HOLDER_CHANGED", HttpStatus.CONFLICT,
                            "ROLE_HOLDER_CHANGED", breakdown);
                }
                // Lời mời/gia hạn/link legacy không chuyển theo role thay
                // thế: chặn kèm breakdown, không để tham chiếu trỏ tới
                // role INACTIVE rồi lỗi muộn khi chấp nhận/gia hạn.
                if (deps.invitations() > 0 || deps.renewals() > 0 || deps.legacyLinks() > 0
                        || outside > 0) {
                    throw new BusinessException("ROLE_RETIREMENT_DEPENDENCIES_EXIST",
                            HttpStatus.CONFLICT, "ROLE_RETIREMENT_DEPENDENCIES_EXIST", breakdown);
                }
                if (deps.working() > 0 && replacementId == null) {
                    throw new BusinessException("ROLE_RETIREMENT_REPLACEMENT_REQUIRED",
                            HttpStatus.CONFLICT, "ROLE_RETIREMENT_REPLACEMENT_REQUIRED", breakdown);
                }
                if (replacementId != null) {
                    BusinessRoles replacement = lockedRoles.get(replacementId);
                    visibility.requireVisible(context, replacement);
                    if (!RoleStatus.ACTIVE.name().equals(replacement.getStatus())
                            || isProtectedCode(replacement.getCode())
                            || !Objects.equals(replacement.getRoleScope(), role.getRoleScope())) {
                        throw denied("ROLE_REPLACEMENT_INVALID");
                    }
                    requireRoleGrantCeiling(actor, context, replacement);
                    if (!uses.isEmpty()) {
                        workingWriter.replaceRetiredRoles(
                                uses.stream().map(MemberRoleImpactApi.WorkingRoleUse::workingId).toList(),
                                id, replacementId);
                        moved = uses.size();
                    }
                    var afterDeps = roleImpact.countRetirementDependencies(id);
                    if (afterDeps.hasAny()) {
                        throw new BusinessException("ROLE_HOLDER_CHANGED", HttpStatus.CONFLICT,
                                "ROLE_HOLDER_CHANGED", dependencyBreakdown(afterDeps, 0));
                    }
                }
            } else {
                // Kích hoạt lại là grant mới toàn bộ permission ACTIVE:
                // trần PROTECTED + capability như tạo/sao chép.
                requireRoleGrantCeiling(actor, context, role);
            }
            role.setStatus(status.name());
            var after = new LinkedHashMap<String, Object>();
            after.put("status", status.name());
            after.put("replacementRoleId", replacementId);
            after.put("movedWorkingCount", moved);
            audit(actor, context, id, "ROLE_STATUS_CHANGE", Map.of("status", before), after);
            entityManager.flush();
            return roleResponse(role, context, List.of(), false, false);
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void transferMerchantRolesToGroup(String merchantId, String groupId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || !actor.assignmentOwner() || !Objects.equals(merchantId, actor.merchantId())) {
            throw denied("ROLE_MANAGEMENT_DENIED");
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
        var ownedIds = new TreeSet<String>();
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
            audits.save(RoleChangeAudit.builder().merchantId(merchantId).groupId(groupId)
                    .actorMembershipId(actor.membershipId()).actorIdentityId(actor.subject())
                    .actorKind("MEMBERSHIP").roleId(roleId).action("ROLE_OWNER_TRANSFER")
                    .beforeState("{\"scope\":\"MERCHANT\",\"contextType\":\"MERCHANT\",\"contextId\":\""
                            + merchantId + "\"}")
                    .afterState("{\"scope\":\"GROUP\",\"contextType\":\"GROUP\",\"contextId\":\""
                            + groupId + "\"}")
                    .correlationId(UUID.randomUUID().toString()).createdAt(Instant.now()).build());
        }
        entityManager.flush();
    }
}
