package com.posadvance.platform.authorization.api.workspace;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Catalogue View/Action do Backend công bố cho hai Portal (AUTH-11, DEC-02/21).
 *
 * <p>View/Action chỉ phục vụ điều hướng giao diện, không phải bằng chứng cấp
 * quyền: mọi command vẫn phải qua Authorization và revalidate trong
 * transaction của module sở hữu. Catalogue ánh xạ permission code đã được cấp
 * thật cho actor sang View/Action tương ứng; permission chưa được cấp không
 * sinh View. Quyền AI dùng tiền tố {@code machine.} theo DEC-15.
 */
public final class ViewActionCatalogue {

    public record View(String id, List<String> actions) {
    }

    /** Một permission cần kiểm tra qua authorizer chính thức để sinh View/Action. */
    public record PermissionView(String permission, String viewId, String action) {
    }

    /** View hệ thống: permission code -> (viewId, action). */
    private static final Map<String, String[]> SYSTEM_VIEWS = new LinkedHashMap<>();

    static {
        SYSTEM_VIEWS.put("SYSTEM_MEMBER_MANAGEMENT", new String[] {"SYSTEM_MEMBERS", "MANAGE"});
        SYSTEM_VIEWS.put("SYSTEM_ROLE_MANAGEMENT", new String[] {"SYSTEM_ROLES", "MANAGE"});
        SYSTEM_VIEWS.put("ROLE_MANAGEMENT", new String[] {"SYSTEM_ROLES", "MANAGE"});
        SYSTEM_VIEWS.put("SYSTEM_CATEGORY_MANAGEMENT", new String[] {"SYSTEM_CATALOG", "MANAGE"});
        SYSTEM_VIEWS.put("SYSTEM_AUDIT_READ", new String[] {"SYSTEM_AUDIT", "READ"});
        SYSTEM_VIEWS.put("SYSTEM_GROUP_MANAGEMENT", new String[] {"SYSTEM_GROUPS", "MANAGE"});
        SYSTEM_VIEWS.put("SYSTEM_MERCHANT_MANAGEMENT", new String[] {"SYSTEM_MERCHANTS", "MANAGE"});
        SYSTEM_VIEWS.put("machine.rule.manage", new String[] {"AI_RULE_GOVERNANCE", "MANAGE"});
        SYSTEM_VIEWS.put("machine.knowledge.review", new String[] {"AI_KNOWLEDGE_REVIEW", "REVIEW"});
        SYSTEM_VIEWS.put("machine.knowledge.publish", new String[] {"AI_KNOWLEDGE_REVIEW", "PUBLISH"});
        SYSTEM_VIEWS.put("machine.model.manage", new String[] {"AI_MODELS", "MANAGE"});
        SYSTEM_VIEWS.put("machine.model.evaluate", new String[] {"AI_MODELS", "EVALUATE"});
        SYSTEM_VIEWS.put("machine.runtime.read", new String[] {"AI_RUNTIME", "READ"});
        SYSTEM_VIEWS.put("machine.job.monitor", new String[] {"AI_JOBS", "MONITOR"});
        SYSTEM_VIEWS.put("machine.job.manage", new String[] {"AI_JOBS", "MANAGE"});
        SYSTEM_VIEWS.put("machine.data_policy.manage", new String[] {"AI_DATA_GOVERNANCE", "MANAGE"});
        SYSTEM_VIEWS.put("machine.membership.reconcile", new String[] {"AI_MEMBERSHIP_RECONCILIATION", "RECONCILE"});
    }

    /** View nghiệp vụ Merchant Portal theo permission code đã cấp. */
    private static final Map<String, String[]> MERCHANT_VIEWS = new LinkedHashMap<>();

    static {
        MERCHANT_VIEWS.put("GROUP_DIRECTORY", new String[] {"GROUP_WORKSPACE", "READ"});
        MERCHANT_VIEWS.put("GROUP_MANAGEMENT", new String[] {"GROUP_WORKSPACE", "EDIT_CAPABILITY_SELECTION"});
        MERCHANT_VIEWS.put("MERCHANT_OVERVIEW", new String[] {"MERCHANT_OVERVIEW", "READ"});
        MERCHANT_VIEWS.put("STORE_OVERVIEW", new String[] {"STORE_OVERVIEW", "READ"});
        MERCHANT_VIEWS.put("machine.conversation.use", new String[] {"AI_ASSISTANT", "USE"});
        MERCHANT_VIEWS.put("machine.document.use", new String[] {"AI_DOCUMENTS", "USE"});
    }

    private ViewActionCatalogue() {
    }

    private static List<View> resolve(Map<String, String[]> catalogue, Set<String> grantedPermissions) {
        Map<String, List<String>> actionsByView = new LinkedHashMap<>();
        if (grantedPermissions != null) {
            catalogue.forEach((permission, viewAction) -> {
                if (grantedPermissions.contains(permission)) {
                    actionsByView.computeIfAbsent(viewAction[0], key -> new ArrayList<>())
                            .add(viewAction[1]);
                }
            });
        }
        return actionsByView.entrySet().stream()
                .map(entry -> new View(entry.getKey(), List.copyOf(entry.getValue())))
                .toList();
    }

    /** View System Portal + AI quản trị từ permission hệ thống đã cấp thật. */
    public static List<View> systemViews(Set<String> grantedPermissions) {
        return resolve(SYSTEM_VIEWS, grantedPermissions);
    }

    /** View Merchant Portal + AI Assistant từ permission nghiệp vụ đã cấp thật. */
    public static List<View> merchantViews(Set<String> grantedPermissions) {
        return resolve(MERCHANT_VIEWS, grantedPermissions);
    }

    /**
     * Permission AI ({@code machine.*}) của Merchant Portal kèm View/Action
     * tương ứng, để caller kiểm tra từng permission qua authorizer chính thức
     * ({@code AuthorizationApi}) trong phạm vi tổ chức đã xác minh của actor
     * nghiệp vụ. Không suy quyền từ JWT claim hay danh sách permission tự khai:
     * View chỉ xuất hiện khi authorizer cho phép permission đó.
     */
    public static List<PermissionView> merchantAiPermissionViews() {
        return MERCHANT_VIEWS.entrySet().stream()
                .filter(entry -> entry.getKey().startsWith("machine."))
                .map(entry -> new PermissionView(entry.getKey(), entry.getValue()[0], entry.getValue()[1]))
                .toList();
    }
}
