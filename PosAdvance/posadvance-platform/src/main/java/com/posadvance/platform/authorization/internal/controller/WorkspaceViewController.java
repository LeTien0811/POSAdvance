package com.posadvance.platform.authorization.internal.controller;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.workspace.ViewActionCatalogue;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.parameters.P;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/authorization/views")
public class WorkspaceViewController {
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final OrganizationBranchApi branches;
    private final com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi workspace;
    private final com.posadvance.platform.store.api.StoreQueryApi stores;
    private final com.posadvance.platform.authorization.api.permission.PermissionQueryApi permissionQuery;
    private final com.posadvance.platform.group.api.GroupQueryApi groups;
    private final com.posadvance.platform.merchant.api.merchant.MerchantQueryApi merchants;
    private final com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi roleQuery;

    public record View(String id, List<String> actions) {
    }

    /** Một mắt xích breadcrumb ngữ cảnh: cấp, mã và tên hiển thị. */
    public record BreadcrumbItem(String type, String id, String name) {
    }

    /**
     * WorkingContext WC-03: nguồn sự thật ngữ cảnh cho UI theo tab.
     * permissions là quyền hiệu lực đã expand MANAGE gồm READ bằng cùng
     * EffectivePermissions với lớp enforce; cờ view cũ vẫn giữ chuyển tiếp.
     * roleCodes là danh sách theo hợp đồng, nhưng nghiệp vụ hiện tại chỉ có
     * một active role cho mỗi ngữ cảnh làm việc (findOwnActiveRoleId số ít)
     * nên danh sách chứa tối đa một mã; khi nghiệp vụ cho nhiều role cùng
     * ngữ cảnh chỉ cần đổi nguồn lấy, không đổi hợp đồng DTO.
     */
    public record WorkingContext(String contextType, String groupId, String merchantId, String storeId,
            List<BreadcrumbItem> breadcrumb, List<String> allowedContextTypes, List<String> roleCodes,
            List<String> permissions) {
    }

    public record StoreChoice(String storeId, String storeName) {
    }

    public record WorkspaceViews(String merchantId, String storeId, String groupId, String membershipId,
            String membershipType, String membershipScope, boolean merchantViewAllowed, boolean groupViewAllowed,
            boolean owner, List<StoreChoice> stores, List<View> views, MembershipDomain membershipDomain,
            String subjectId, WorkingContext workingContext) {

        /**
         * Giữ tương thích cho các caller/test cũ chưa truyền membershipDomain hoặc
         * subjectId.
         */
        public WorkspaceViews(String merchantId, String storeId, String groupId, String membershipId,
                String membershipType, String membershipScope, boolean merchantViewAllowed, boolean groupViewAllowed,
                boolean owner, List<StoreChoice> stores, List<View> views) {
            this(merchantId, storeId, groupId, membershipId, membershipType, membershipScope,
                    merchantViewAllowed, groupViewAllowed, owner, stores, views, null, null, null);
        }

        /**
         * Giữ tương thích cho các caller/test đã truyền membershipDomain nhưng chưa
         * truyền subjectId.
         */
        public WorkspaceViews(String merchantId, String storeId, String groupId, String membershipId,
                String membershipType, String membershipScope, boolean merchantViewAllowed, boolean groupViewAllowed,
                boolean owner, List<StoreChoice> stores, List<View> views, MembershipDomain membershipDomain) {
            this(merchantId, storeId, groupId, membershipId, membershipType, membershipScope,
                    merchantViewAllowed, groupViewAllowed, owner, stores, views, membershipDomain, null, null);
        }

        /**
         * Giữ tương thích cho caller/test đã truyền subjectId nhưng chưa truyền
         * workingContext WC-03.
         */
        public WorkspaceViews(String merchantId, String storeId, String groupId, String membershipId,
                String membershipType, String membershipScope, boolean merchantViewAllowed, boolean groupViewAllowed,
                boolean owner, List<StoreChoice> stores, List<View> views, MembershipDomain membershipDomain,
                String subjectId) {
            this(merchantId, storeId, groupId, membershipId, membershipType, membershipScope,
                    merchantViewAllowed, groupViewAllowed, owner, stores, views, membershipDomain, subjectId, null);
        }
    }

    /** Tương thích caller/test cũ chưa gửi header ngữ cảnh. */
    public WorkspaceViews resolve(String storeId) {
        return resolve(storeId, null, null);
    }

    @GetMapping
    @Transactional(readOnly = true)
    public WorkspaceViews resolve(@RequestParam(required = false) String storeId,
            @RequestHeader(value = com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders.ID_HEADER, required = false) String contextId) {
        var actor = actors.current();

        if (actor == null || actor.membershipId() == null) {
            throw denied();
        }
        // WC-03: header ngữ cảnh của tab được đối chiếu nhánh quyền;
        // thiếu header (kể cả reload từ modal) mặc định membershipScope.
        var context = com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders
                .resolve(actor, contextType, contextId, branches);

        if ("SYSTEM".equals(actor.membershipScope())) {
            // View/Action hệ thống + AI từ permission đã cấp thật; không kèm
            // Merchant/Store giả và không hợp nhất quyền nghiệp vụ.
            var granted = permissionQuery.findOwnActivePermissions(actor).stream()
                    .map(PermissionsResponse::getCode)
                    .collect(Collectors.toSet());

            var systemViews = ViewActionCatalogue
                    .systemViews(granted).stream()
                    .map(view -> new View(view.id(), view.actions()))
                    .toList();
            // Không gọi ownRoleCodes(): hàm đó đi qua MemberContext nghiệp vụ
            // (refreshCurrentContext đòi merchant/group) nên actor SYSTEM
            // luôn bị USER_CONTEXT_NOT_FOUND. Role hệ thống đã phản ánh qua
            // permissions thật ở trên; roleCodes để rỗng ở ngữ cảnh SYSTEM.
            var systemContext = new WorkingContext("SYSTEM", null, null, null, List.of(),
                    List.of("SYSTEM"), List.of(),
                    com.posadvance.platform.authorization.api.permission.EffectivePermissions
                            .expand(granted));
            return new WorkspaceViews(null, null, null, actor.membershipId(), actor.membershipType(),
                    "SYSTEM", false, false, false, List.of(), systemViews, actor.membershipDomain(),
                    actor.subject(), systemContext);
        }
        String selectedStore = context.headerPresent() && "STORE".equals(context.contextType())
                ? context.storeId()
                : context.headerPresent() ? null
                : storeId == null ? actor.storeId() : storeId;
        if (selectedStore != null && !context.headerPresent()) {
            if (actor.storeId() != null && !actor.storeId().equals(selectedStore))
                throw denied();
            if (branches.findActiveStoreBranch(selectedStore)
                    .filter(branch -> Objects.equals(actor.merchantId(), branch.merchantId())).isEmpty())
                throw denied();
        }
        // WC-03: khi có header, views/actions đánh giá tại tổ chức đích đã
        // xác thực (kèm tổ chức cha), không theo merchantId gốc của actor;
        // GROUP_OWNER xuống Store con không mất menu cấp Store/Merchant.
        String evalGroupId = context.headerPresent() ? context.groupId() : actor.groupId();
        String evalMerchantId = context.headerPresent() ? context.merchantId() : actor.merchantId();
        var views = new ArrayList<View>();
        // DEFECT-01: businessViewAllowed là quyền vào Group (BUSINESS) presentation
        // context phía FE, dựa trên GROUP_DIRECTORY đã xác minh qua AuthorizationApi
        // tại đúng groupId — không suy từ presentationScope (không bao giờ là
        // BUSINESS).
        // Có header xuống cấp dưới thì không công bố view cấp Group nữa,
        // tránh menu thừa ở trang chưa migrate; groupViewAllowed vẫn giữ
        // cho bộ chuyển workspace quay lên.
        boolean groupCapable = "GROUP".equals(actor.membershipScope()) && actor.groupId() != null
                && allows(actor, "GROUP_DIRECTORY", "GROUP", evalGroupId, selectedStore, evalMerchantId);
        boolean groupWorkspaceAllowed = groupCapable
                && (!context.headerPresent() || "GROUP".equals(context.contextType()));
        if (groupWorkspaceAllowed) {
            views.add(new View("GROUP_WORKSPACE",
                    allows(actor, "GROUP_MANAGEMENT", "GROUP", evalGroupId, selectedStore, evalMerchantId)
                            ? List.of("EDIT_CAPABILITY_SELECTION")
                            : List.of()));
        }
        if (evalMerchantId != null && selectedStore == null && !"STORE".equals(actor.membershipScope())
                && allows(actor, "MERCHANT_OVERVIEW", "MERCHANT", evalMerchantId, null, evalMerchantId)) {
            views.add(new View("MERCHANT_OVERVIEW", List.of()));
        }
        if (selectedStore != null && allows(actor, "STORE_OVERVIEW", "STORE", selectedStore, selectedStore, evalMerchantId)) {
            views.add(new View("STORE_OVERVIEW", List.of()));
        }
        {
            // DEFECT-02: phân giải View/Action theo scope của từng permission.
            // GROUP không bắt buộc merchantId; MERCHANT/STORE/BUSINESS vẫn bắt buộc
            // context tương ứng hợp lệ, không dùng Merchant ID giả, không hợp nhất
            // quyền giữa các Merchant/Store.
            // Công bố thêm View/Action vận hành dựa trên permission thực sự
            // được cấp
            // và đã tái xác thực qua AuthorizationApi cho đúng nhánh Merchant/Store đang
            // làm việc.
            var ownPermissions = permissionQuery.findOwnActivePermissions(actor);
            java.util.Map<String, com.posadvance.platform.authorization.api.permission.PermissionScope> scopeByCode = new java.util.LinkedHashMap<>();
            if (ownPermissions != null) {
                for (var permission : ownPermissions) {
                    if (permission != null && permission.getCode() != null && !permission.getCode().isBlank()) {
                        scopeByCode.putIfAbsent(permission.getCode(), permission.getPermissionScope());
                    }
                }
            }
            // Baseline candidates are not grants: each still passes the live authorizer.
            if (selectedStore != null && "STORE".equals(actor.membershipScope())) {
                for (String action : com.posadvance.platform.authorization.internal.service.StoreStaffBaseline.ACTIONS) {
                    scopeByCode.putIfAbsent(action,
                            com.posadvance.platform.authorization.api.permission.PermissionScope.STORE);
                }
            }
            java.util.Map<String, List<String>> businessActionsByView = new java.util.LinkedHashMap<>();
            for (var permissionView : com.posadvance.platform.authorization.api.workspace.ViewActionCatalogue
                    .merchantBusinessPermissionViews()) {
                if (!scopeByCode.containsKey(permissionView.permission())) {
                    continue;
                }
                var permScope = scopeByCode.get(permissionView.permission());
                String resourceType;
                String resourceId;
                String evalStoreId;
                if (permScope == com.posadvance.platform.authorization.api.permission.PermissionScope.STORE) {
                    if (selectedStore == null) {
                        continue;
                    }
                    resourceType = "STORE";
                    resourceId = selectedStore;
                    evalStoreId = selectedStore;
                } else if (permScope == com.posadvance.platform.authorization.api.permission.PermissionScope.GROUP) {
                    if (evalGroupId == null) {
                        continue;
                    }
                    resourceType = "GROUP";
                    resourceId = evalGroupId;
                    evalStoreId = selectedStore;
                } else if (permScope == com.posadvance.platform.authorization.api.permission.PermissionScope.MERCHANT
                        || permScope == com.posadvance.platform.authorization.api.permission.PermissionScope.BUSINESS) {
                    if (evalMerchantId != null) {
                        resourceType = "MERCHANT";
                        resourceId = evalMerchantId;
                    } else if (context.headerPresent() && "GROUP".equals(context.contextType())
                            && evalGroupId != null && "GROUP".equals(actor.membershipScope())) {
                        // Ở ngữ cảnh GROUP chưa chọn Merchant con: quyền quản trị
                        // scope MERCHANT/BUSINESS của actor GROUP được đánh giá tại
                        // chính Group của actor (kế thừa xuống nhánh con), nếu không
                        // sidebar GROUP trống dù GROUP_OWNER có grant thật. Authorizer
                        // vẫn kiểm tra resource thuộc nhánh và mã quyền đã cấp;
                        // quyền scope STORE không công bố ở đây vì chưa chọn Store.
                        resourceType = "GROUP";
                        resourceId = evalGroupId;
                    } else {
                        continue;
                    }
                    evalStoreId = selectedStore;
                } else {
                    // SYSTEM/null scope không thuộc operational catalogue: fail-closed.
                    continue;
                }
                if (allows(actor, permissionView.permission(), resourceType, resourceId, evalStoreId, evalMerchantId)) {
                    businessActionsByView.computeIfAbsent(permissionView.viewId(), key -> new ArrayList<>())
                            .add(permissionView.action());
                }
            }
            businessActionsByView.forEach((viewId, actions) -> views.add(new View(
                    viewId,
                    actions.stream().distinct().toList())));
        }
        // AI Assistant readiness: công bố AI_ASSISTANT/AI_DOCUMENTS chỉ khi
        // authorizer chính thức cho phép permission machine.* tương ứng trong
        // nhánh tổ chức đã xác minh của actor nghiệp vụ; không suy từ JWT.
        String aiScopeType = context.headerPresent() ? context.contextType()
                : switch (actor.membershipScope() == null ? "" : actor.membershipScope()) {
                    case "GROUP" -> "GROUP";
                    case "STORE" -> "STORE";
                    default -> "MERCHANT";
                };
        String aiScopeId = switch (aiScopeType) {
            case "GROUP" -> evalGroupId;
            case "STORE" -> selectedStore;
            default -> evalMerchantId;
        };
        if (aiScopeId != null) {
            for (var permissionView : com.posadvance.platform.authorization.api.workspace.ViewActionCatalogue
                    .merchantAiPermissionViews()) {
                if (allows(actor, permissionView.permission(), aiScopeType, aiScopeId, selectedStore, evalMerchantId)) {
                    views.add(new View(permissionView.viewId(), List.of(permissionView.action())));
                }
            }
        }
        var choices = new ArrayList<StoreChoice>();
        if (evalMerchantId != null) {
            workspace.requireMerchant(actor, evalMerchantId, false);
            var visibleStores = workspace.visibleStoreIds(actor).stream()
                    .filter(id -> branches.findActiveStoreBranch(id)
                            .filter(branch -> evalMerchantId.equals(branch.merchantId())).isPresent())
                    .toList();
            var details = stores.findStoresByIds(visibleStores);
            for (String id : visibleStores) {
                var detail = details.get(id);
                if (detail != null)
                    choices.add(new StoreChoice(id, detail.storeName()));
            }
        }

        // The selected Group child is a Merchant UI context. The actor's actual
        // authorization scope stays GROUP.
        String presentationScope = context.headerPresent() ? context.contextType()
                : "GROUP".equals(actor.membershipScope()) && actor.merchantId() != null
                ? "MERCHANT"
                : actor.membershipScope();
        var workingContext = buildWorkingContext(actor, context, selectedStore, presentationScope,
                groupCapable, choices);
        return new WorkspaceViews(evalMerchantId, selectedStore, evalGroupId, actor.membershipId(),
                actor.membershipType(), presentationScope, "MERCHANT".equals(presentationScope),
                groupCapable, actor.assignmentOwner(), List.copyOf(choices), List.copyOf(views),
                actor.membershipDomain(), actor.subject(), workingContext);
    }

    /**
     * Dựng WorkingContext WC-03 từ actor đã xác minh: breadcrumb lấy tên qua
     * Query API của module sở hữu, permissions expand MANAGE gồm READ bằng
     * cùng EffectivePermissions với lớp enforce.
     */
    private WorkingContext buildWorkingContext(CurrentActorContext actor,
            com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders.ResolvedContext context,
            String selectedStore,
            String presentationScope, boolean groupWorkspaceAllowed, List<StoreChoice> choices) {
        String contextType = selectedStore != null ? "STORE" : presentationScope;
        // Khi có header, breadcrumb và mã tổ chức phản ánh đúng đích đã
        // xác thực (kèm tổ chức cha), không phải scope gốc của actor.
        String groupId = context.headerPresent() ? context.groupId() : actor.groupId();
        String merchantId = context.headerPresent() ? context.merchantId() : actor.merchantId();
        var breadcrumb = new ArrayList<BreadcrumbItem>();
        // Breadcrumb fallback an toàn: bản ghi không tìm thấy hoặc tên null
        // thì giữ mắt xích với tên bằng ID, không làm sập màn hình đăng nhập.
        if (groupId != null) {
            var group = groups.findById(groupId);
            String name = group == null ? null
                    : group.map(com.posadvance.platform.group.api.GroupSummary::name).orElse(null);
            breadcrumb.add(new BreadcrumbItem("GROUP", groupId,
                    name == null || name.isBlank() ? groupId : name));
        }
        if (merchantId != null) {
            var merchant = merchants.findById(merchantId);
            String name = merchant == null ? null
                    : merchant.map(com.posadvance.platform.merchant.api.dto.MerchantSummaryDto::displayName)
                            .orElse(null);
            breadcrumb.add(new BreadcrumbItem("MERCHANT", merchantId,
                    name == null || name.isBlank() ? merchantId : name));
        }
        if (selectedStore != null) {
            var store = stores.findStoreById(selectedStore);
            String name = store == null ? null
                    : store.map(com.posadvance.platform.store.api.dto.StoreSummaryDto::storeName).orElse(null);
            breadcrumb.add(new BreadcrumbItem("STORE", selectedStore,
                    name == null || name.isBlank() ? selectedStore : name));
        }
        var allowed = new ArrayList<String>();
        if (groupWorkspaceAllowed) {
            allowed.add("GROUP");
        }
        if (!"STORE".equals(actor.membershipScope())
                && (actor.merchantId() != null || "GROUP".equals(actor.membershipScope()))) {
            allowed.add("MERCHANT");
        }
        if (selectedStore != null || !choices.isEmpty() || "GROUP".equals(actor.membershipScope())) {
            allowed.add("STORE");
        }
        var own = permissionQuery.findOwnActivePermissions(actor);
        // Có header thì permissions lọc theo cấp đích; thiếu header giữ
        // toàn bộ quyền hiệu lực như client cũ.
        var grantedCodes = own == null ? List.<String>of()
                : own.stream()
                        .filter(permission -> !context.headerPresent()
                                || scopeMatchesContext(permission.getPermissionScope(), contextType))
                        .map(PermissionsResponse::getCode).toList();
        return new WorkingContext(contextType, groupId, merchantId, selectedStore,
                List.copyOf(breadcrumb), List.copyOf(allowed), ownRoleCodes(),
                com.posadvance.platform.authorization.api.permission.EffectivePermissions.expand(grantedCodes));
    }

    private boolean scopeMatchesContext(
            com.posadvance.platform.authorization.api.permission.PermissionScope scope, String contextType) {
        if (scope == null) {
            return false;
        }
        return switch (contextType) {
            // GROUP kế thừa quyền quản trị scope MERCHANT/BUSINESS trong nhánh
            // của mình; scope STORE/SYSTEM không công bố ở cấp Group.
            case "GROUP" -> scope == com.posadvance.platform.authorization.api.permission.PermissionScope.GROUP
                    || scope == com.posadvance.platform.authorization.api.permission.PermissionScope.BUSINESS
                    || scope == com.posadvance.platform.authorization.api.permission.PermissionScope.MERCHANT;
            case "MERCHANT" -> scope == com.posadvance.platform.authorization.api.permission.PermissionScope.MERCHANT
                    || scope == com.posadvance.platform.authorization.api.permission.PermissionScope.BUSINESS;
            // BUSINESS (MEMBER_*/MEMBER_ROLE_*) dùng chung mọi WorkingContext
            // nghiệp vụ: ở STORE vẫn phải công bố MEMBER_ROLE_MANAGE/
            // ROLE_MANAGEMENT để FE hiện thao tác sao chép/quản lý role STORE,
            // khớp PermissionQueryApiImpl.allowedScopes(STORE). Backend vẫn
            // enforce quyền + stewardship ở từng endpoint.
            case "STORE" -> scope == com.posadvance.platform.authorization.api.permission.PermissionScope.STORE
                    || scope == com.posadvance.platform.authorization.api.permission.PermissionScope.BUSINESS;
            default -> false;
        };
    }

    private List<String> ownRoleCodes() {
        var role = roleQuery.findOwnActiveRole();
        if (role == null || role.isEmpty() || role.get().getCode() == null) {
            return List.of();
        }
        return List.of(role.get().getCode());
    }

    private boolean allows(CurrentActorContext actor, String permission, String type, String id, String storeId,
            String expectedMerchantId) {
        var decision = authorization.author(permission, type, id, storeId, actor.subject());
        // Workspace chỉ công bố capability đã qua kiểm tra quyền; endpoint nghiệp vụ
        // vẫn kiểm tra ca.
        if (decision != null && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason()))
            return true;
        // Decision của actor GROUP tại Merchant con mang merchantId đích
        // (scopedPermit), nên đối chiếu với merchant đang đánh giá thay vì
        // merchantId gốc của actor, tránh ẩn nhầm menu cấp dưới.
        return decision != null && decision.isAllowed() && actor.membershipId().equals(decision.membershipId())
                && (decision.merchantId() == null
                        || Objects.equals(expectedMerchantId, decision.merchantId())
                        || Objects.equals(actor.merchantId(), decision.merchantId()));
    }

    private BusinessException denied() {
        return new BusinessException("WORKSPACE_VIEW_SCOPE_DENIED", HttpStatus.FORBIDDEN);
    }
}
