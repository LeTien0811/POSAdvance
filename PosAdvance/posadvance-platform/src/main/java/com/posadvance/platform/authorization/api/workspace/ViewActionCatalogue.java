package com.posadvance.platform.authorization.api.workspace;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Catalogue View/Action do Backend công bố cho hai Portal (AUTH-11, DEC-02/21).
 *
 * <p>
 * View/Action chỉ phục vụ điều hướng giao diện, không phải bằng chứng cấp
 * quyền: mọi command vẫn phải qua Authorization và revalidate trong
 * transaction của module sở hữu. Catalogue ánh xạ permission code đã được cấp
 * thật cho actor sang View/Action tương ứng; permission chưa được cấp không
 * sinh View. Quyền AI dùng tiền tố {@code machine.} theo DEC-15.
 */
public final class ViewActionCatalogue {

    public record View(String id, List<String> actions) {
    }

    /**
     * Một permission cần kiểm tra qua authorizer chính thức để sinh View/Action.
     */
    public record PermissionView(String permission, String viewId, String action) {
    }

    /** View hệ thống: permission code -> (viewId, action). */
    private static final Map<String, String[]> SYSTEM_VIEWS = new LinkedHashMap<>();

    static {
        // SystemMembershipController requires SYSTEM_ACCESS_MANAGE, not the legacy menu
        // code.
        SYSTEM_VIEWS.put("SYSTEM_ACCESS_MANAGE", new String[] { "SYSTEM_MEMBERS", "ACCESS_MANAGE" });
        SYSTEM_VIEWS.put("SYSTEM_ROLE_MANAGEMENT", new String[] { "SYSTEM_ROLES", "MANAGE" });
        SYSTEM_VIEWS.put("ROLE_MANAGEMENT", new String[] { "SYSTEM_ROLES", "MANAGE" });
        SYSTEM_VIEWS.put("SYSTEM_CATEGORY_MANAGEMENT", new String[] { "SYSTEM_CATALOG", "MANAGE" });
        // Commit 1 Category đợt 1: cặp chuẩn mới song song legacy qua UAT.
        SYSTEM_VIEWS.put("SYSTEM_CATEGORY_READ", new String[] { "SYSTEM_CATALOG", "READ" });
        SYSTEM_VIEWS.put("SYSTEM_CATEGORY_MANAGE", new String[] { "SYSTEM_CATALOG", "MANAGE" });
        // Media Dot 2 Commit 1a (V5_140): cap chuan Product he thong.
        SYSTEM_VIEWS.put("SYSTEM_PRODUCT_READ", new String[] { "SYSTEM_PRODUCTS", "READ" });
        SYSTEM_VIEWS.put("SYSTEM_PRODUCT_MANAGE", new String[] { "SYSTEM_PRODUCTS", "MANAGE" });
        // Dot 3A Commit 1 (V5_142): UOM/VAT he thong, legacy
        // SYSTEM_UNIT_MANAGEMENT song song qua UAT 3A-3B-4.
        SYSTEM_VIEWS.put("SYSTEM_UNIT_MANAGEMENT", new String[] { "SYSTEM_UOM", "MANAGE" });
        SYSTEM_VIEWS.put("SYSTEM_UOM_READ", new String[] { "SYSTEM_UOM", "READ" });
        SYSTEM_VIEWS.put("SYSTEM_UOM_MANAGE", new String[] { "SYSTEM_UOM", "MANAGE" });
        SYSTEM_VIEWS.put("SYSTEM_VAT_READ", new String[] { "SYSTEM_VAT", "READ" });
        SYSTEM_VIEWS.put("SYSTEM_VAT_MANAGE", new String[] { "SYSTEM_VAT", "MANAGE" });
        SYSTEM_VIEWS.put("SYSTEM_AUDIT_READ", new String[] { "SYSTEM_AUDIT", "READ" });
        SYSTEM_VIEWS.put("SYSTEM_GROUP_MANAGEMENT", new String[] { "SYSTEM_GROUPS", "MANAGE" });
        SYSTEM_VIEWS.put("SYSTEM_MERCHANT_MANAGEMENT", new String[] { "SYSTEM_MERCHANTS", "MANAGE" });
        SYSTEM_VIEWS.put("machine.rule.manage", new String[] { "AI_RULE_GOVERNANCE", "MANAGE" });
        // Ánh xạ chính xác quyền các Django API; chỉ công bố thao tác UI, không cấp quyền.
        SYSTEM_VIEWS.put("machine.rule.read", new String[] { "AI_RULE_GOVERNANCE", "READ" });
        SYSTEM_VIEWS.put("machine.rule.create", new String[] { "AI_RULE_GOVERNANCE", "CREATE" });
        SYSTEM_VIEWS.put("machine.rule.update", new String[] { "AI_RULE_GOVERNANCE", "UPDATE" });
        SYSTEM_VIEWS.put("machine.rule.approve", new String[] { "AI_RULE_GOVERNANCE", "APPROVE" });
        SYSTEM_VIEWS.put("machine.knowledge.review", new String[] { "AI_KNOWLEDGE_REVIEW", "REVIEW" });
        SYSTEM_VIEWS.put("machine.knowledge.publish", new String[] { "AI_KNOWLEDGE_REVIEW", "PUBLISH" });
        SYSTEM_VIEWS.put("machine.legal.search", new String[] { "AI_KNOWLEDGE_REVIEW", "READ" });
        SYSTEM_VIEWS.put("machine.legal.create", new String[] { "AI_KNOWLEDGE_REVIEW", "CREATE" });
        SYSTEM_VIEWS.put("machine.legal.approve", new String[] { "AI_KNOWLEDGE_REVIEW", "APPROVE_DOCUMENT" });
        SYSTEM_VIEWS.put("machine.legal.index.release", new String[] { "AI_KNOWLEDGE_REVIEW", "INDEX_READ" });
        SYSTEM_VIEWS.put("machine.legal.index.release", new String[] { "AI_KNOWLEDGE_REVIEW", "INDEX_READ" });
        SYSTEM_VIEWS.put("machine.model.manage", new String[] { "AI_MODELS", "MANAGE" });
        SYSTEM_VIEWS.put("machine.model.evaluate", new String[] { "AI_MODELS", "EVALUATE" });
        SYSTEM_VIEWS.put("machine.runtime.read", new String[] { "AI_RUNTIME", "READ" });
        SYSTEM_VIEWS.put("machine.job.monitor", new String[] { "AI_JOBS", "MONITOR" });
        SYSTEM_VIEWS.put("machine.job.manage", new String[] { "AI_JOBS", "MANAGE" });
        SYSTEM_VIEWS.put("machine.job.retry", new String[] { "AI_JOBS", "RETRY" });
        SYSTEM_VIEWS.put("machine.job.cancel", new String[] { "AI_JOBS", "CANCEL" });
        SYSTEM_VIEWS.put("machine.job.replay.admin", new String[] { "AI_JOBS", "READ_DLQ" });
        SYSTEM_VIEWS.put("machine.data_policy.manage", new String[] { "AI_DATA_GOVERNANCE", "MANAGE" });
        SYSTEM_VIEWS.put("machine.membership.reconcile", new String[] { "AI_MEMBERSHIP_RECONCILIATION", "RECONCILE" });
    }

    /** View nghiệp vụ Merchant Portal theo permission code đã cấp. */
    private static final Map<String, String[]> MERCHANT_VIEWS = new LinkedHashMap<>();

    /**
     * View vận hành nghiệp vụ Merchant/Store tách riêng để giữ tương thích
     * GROUP_WORKSPACE/OVERVIEW/AI.
     */
    private static final Map<String, String[]> MERCHANT_BUSINESS_VIEWS = new LinkedHashMap<>();

    /** Mã canonical -> các (view, action legacy) tương đương ALIAS/CONSOLIDATE. */
    private static final Map<String, List<String[]>> CANONICAL_VIEWS = new LinkedHashMap<>();

    static {
        MERCHANT_VIEWS.put("GROUP_DIRECTORY", new String[] { "GROUP_WORKSPACE", "READ" });
        MERCHANT_VIEWS.put("GROUP_MANAGEMENT", new String[] { "GROUP_WORKSPACE", "EDIT_CAPABILITY_SELECTION" });
        MERCHANT_VIEWS.put("MERCHANT_OVERVIEW", new String[] { "MERCHANT_OVERVIEW", "READ" });
        MERCHANT_VIEWS.put("STORE_OVERVIEW", new String[] { "STORE_OVERVIEW", "READ" });
        MERCHANT_VIEWS.put("machine.conversation.use", new String[] { "AI_ASSISTANT", "USE" });
        MERCHANT_VIEWS.put("machine.document.use", new String[] { "AI_DOCUMENTS", "USE" });

        // Catalog & Sản phẩm & Giá
        registerBusinessView("CATEGORY_CATALOG", "CATEGORIES");
        registerBusinessView("CATEGORY_MANAGEMENT", "CATEGORIES");
        registerBusinessView("CATEGORY_ADOPTION", "CATEGORIES");
        registerBusinessView("PRODUCT_CATALOG", "PRODUCTS");
        registerBusinessView("PRODUCT_MANAGEMENT", "PRODUCTS");
        registerBusinessView("PRODUCT_TEMPLATE_MANAGEMENT", "PRODUCTS");
        registerBusinessView("PRODUCT_ADOPTION", "PRODUCTS");
        registerBusinessView("PRODUCT_DISTRIBUTION", "PRODUCTS");
        registerBusinessView("PRODUCT_STORE_CONFIGURATION", "PRODUCTS");
        // Dot 3A Commit 1 (V5_142): don vi tinh cua doanh nghiep.
        registerBusinessView("UOM_READ", "UNITS");
        registerBusinessView("UOM_MANAGE", "UNITS");
        registerBusinessView("PRICE_CATALOG", "PRICING");
        registerBusinessView("PRICE_MANAGEMENT", "PRICING");
        registerBusinessView("PRICE_SCHEDULING", "PRICING");
        registerBusinessView("BULK_PRICE_MANAGEMENT", "PRICING");
        registerBusinessView("PROMOTION_CATALOG", "PRICING");
        registerBusinessView("PROMOTION_MANAGEMENT", "PRICING");

        // Bán hàng, POS & Đổi trả
        registerBusinessView("POS_OPERATION", "POS");
        registerBusinessView("ORDER_CREATE", "POS");
        registerBusinessView("ORDER_PAYMENT_CONFIRM", "POS");
        registerBusinessView("ORDER_PAYMENT_CONFIRM_OWN", "POS");
        registerBusinessView("ORDER_DIRECTORY", "ORDERS");
        registerBusinessView("ORDER_READ_OWN", "ORDERS");
        registerBusinessView("ORDER_READ_STORE", "ORDERS");
        registerCanonicalView("ORDER_READ_STORE", "ORDERS", "ORDER_DIRECTORY");
        registerBusinessView("ORDER_CANCELLATION", "ORDERS");
        registerBusinessView("ORDER_RECEIPT", "ORDERS");
        registerBusinessView("SALES_REPORT", "ORDERS");
        registerBusinessView("ORDER_RETURN_REQUEST", "SALES_RETURNS");
        registerBusinessView("ORDER_RETURN_INSPECTION", "SALES_RETURNS");
        registerBusinessView("ORDER_RETURN_APPROVAL", "SALES_RETURNS");
        registerBusinessView("REFUND_REQUEST", "SALES_RETURNS");
        registerBusinessView("REFUND_APPROVAL", "SALES_RETURNS");
        registerBusinessView("REFUND_DISBURSEMENT", "SALES_RETURNS");
        registerBusinessView("REFUND_HISTORY", "SALES_RETURNS");

        // Kho & Chứng từ kho
        registerBusinessView("INVENTORY_OVERVIEW", "INVENTORY");
        registerBusinessView("INVENTORY_LOT_MANAGEMENT", "INVENTORY");
        registerBusinessView("INVENTORY_MOVEMENT_HISTORY", "INVENTORY");
        registerBusinessView("INVENTORY_REPORT", "INVENTORY");
        registerBusinessView("INVENTORY_ADJUST", "INVENTORY");
        registerBusinessView("INVENTORY_COST_VIEW", "INVENTORY");
        registerBusinessView("INVENTORY_ALERTS", "INVENTORY");
        registerBusinessView("STOCK_DOCUMENT_HISTORY", "STOCK");
        registerBusinessView("STOCK_RECEIPT_MANAGEMENT", "STOCK");
        registerBusinessView("STOCK_ISSUE_MANAGEMENT", "STOCK");
        registerBusinessView("STOCK_TRANSFER_MANAGEMENT", "STOCK");
        registerBusinessView("STOCK_TRANSFER_DISPATCH", "STOCK");
        registerBusinessView("STOCK_TRANSFER_RECEIVING", "STOCK");
        registerBusinessView("STOCK_TRANSFER_REVERSAL", "STOCK");
        registerBusinessView("STOCKTAKE_MANAGEMENT", "STOCK");
        registerBusinessView("STOCK_DISCREPANCY_APPROVAL", "STOCK");
        registerBusinessView("STOCK_ADJUSTMENT_MANAGEMENT", "STOCK");
        registerBusinessView("STOCK_DISPOSAL_MANAGEMENT", "STOCK");

        // Khách hàng & Nhà cung cấp
        registerBusinessView("CUSTOMER_DIRECTORY", "CUSTOMERS");
        registerBusinessView("CUSTOMER_OPERATION", "CUSTOMERS");
        registerBusinessView("SUPPLIER_DIRECTORY", "SUPPLIERS");
        registerBusinessView("SUPPLIER_OPERATION", "SUPPLIERS");

        // Cửa hàng, Nhân sự & Phân quyền
        registerBusinessView("STORE_DIRECTORY", "STORES");
        registerBusinessView("STORE_MANAGEMENT", "STORES");
        registerBusinessView("STORE_LIFECYCLE_MANAGEMENT", "STORES");
        registerBusinessView("STORE_CONFIGURATION", "STORES");
        registerBusinessView("STORE_STAFF_ASSIGNMENT", "STORES");
        registerBusinessView("MEMBERSHIP_DIRECTORY", "STAFF");
        registerBusinessView("MEMBERSHIP_MANAGEMENT", "STAFF");
        registerBusinessView("MEMBERSHIP_INVITATION", "STAFF");
        registerBusinessView("MEMBERSHIP_TERMINATION", "STAFF");
        registerBusinessView("MEMBERSHIP_CHANGE_REQUEST", "STAFF");
        registerBusinessView("MEMBERSHIP_REQUEST_APPROVAL", "STAFF");
        registerBusinessView("ROLE_DIRECTORY", "ROLES");
        registerBusinessView("ROLE_MANAGEMENT", "ROLES");
        // Commit 1 customer role: mã chuẩn mới song song mã cũ trong chuyển đổi.
        registerBusinessView("MEMBER_ROLE_READ", "ROLES");
        registerBusinessView("MEMBER_ROLE_MANAGE", "ROLES");
        registerBusinessView("ROLE_ASSIGNMENT", "ROLES");
        registerBusinessView("ROLE_AUDIT_READ", "ROLES");

        // Tài chính, Ca tiền & Kế toán thuế
        registerBusinessView("PAYMENT_DIRECTORY", "FINANCE");
        registerBusinessView("PAYMENT_OPERATION", "FINANCE");
        registerBusinessView("PAYMENT_CONFIGURATION", "FINANCE");
        registerBusinessView("PAYMENT_RECONCILIATION", "FINANCE");
        registerBusinessView("PAYMENT_EXCEPTION_MANAGEMENT", "FINANCE");
        registerBusinessView("FINANCE_EXCEL_RECONCILIATION", "FINANCE");
        registerBusinessView("FINANCIAL_REPORT", "FINANCE");
        registerBusinessView("CASH_FLOW_REPORT", "FINANCE");
        registerBusinessView("PAYMENT_PROVIDER_VERIFICATION", "FINANCE");
        registerBusinessView("CASH_SHIFT_OPERATION", "CASH_SHIFTS");
        registerBusinessView("CASH_SHIFT_MANAGEMENT", "CASH_SHIFTS");
        registerBusinessView("CASH_SHIFT_RECONCILIATION", "CASH_SHIFTS");
        registerBusinessView("CASH_SHIFT_APPROVAL", "CASH_SHIFTS");
        registerBusinessView("TAX_PROFILE_VIEW", "ACCOUNTING");
        registerBusinessView("TAX_PROFILE_MANAGEMENT", "ACCOUNTING");
        registerBusinessView("TAX_REPORT", "ACCOUNTING");
        registerBusinessView("TAX_EVIDENCE_VIEW", "ACCOUNTING");
        registerBusinessView("ACCOUNTING_REPORT", "ACCOUNTING");
        registerBusinessView("ACCOUNTING_LEDGER_MANAGEMENT", "ACCOUNTING");
        registerBusinessView("ACCOUNTING_RECONCILIATION", "ACCOUNTING");
        registerBusinessView("INVOICE_DIRECTORY", "ACCOUNTING");
        registerBusinessView("INVOICE_MANAGEMENT", "ACCOUNTING");

        // Chính sách, KPI, Cài đặt doanh nghiệp & Hàng đợi
        registerBusinessView("POLICY_CATALOG", "POLICIES");
        registerBusinessView("POLICY_MANAGE", "POLICIES");
        registerBusinessView("POLICY_AUDIT", "POLICIES");
        registerBusinessView("POLICY_APPROVE", "POLICIES");
        registerBusinessView("POLICY_ASSIGN", "POLICIES");
        registerBusinessView("KPI_OVERVIEW", "KPI");
        registerBusinessView("KPI_MANAGEMENT", "KPI");
        registerBusinessView("KPI_ASSIGNMENT", "KPI");
        registerBusinessView("KPI_PERFORMANCE_REPORT", "KPI");
        registerBusinessView("MERCHANT_DIRECTORY", "MERCHANT_SETTINGS");
        registerBusinessView("MERCHANT_MANAGEMENT", "MERCHANT_SETTINGS");
        registerBusinessView("MERCHANT_CONFIGURATION", "MERCHANT_SETTINGS");
        registerBusinessView("BUSINESS_OVERVIEW", "WORKSPACE_OPS");
        registerBusinessView("WORK_QUEUE", "WORKSPACE_OPS");
        registerBusinessView("BUSINESS_PERFORMANCE_REPORT", "WORKSPACE_OPS");
        registerBusinessView("OPERATIONAL_ALERTS", "WORKSPACE_OPS");

        // ALIAS/CONSOLIDATE backend sync (DEC-AUTH canonical catalog): actor chỉ có
        // mã canonical đã seed vẫn sinh cùng View/Action legacy mà FE đang gate.
        // Đây chỉ là điều hướng; endpoint vẫn enforce mã canonical thật.
        registerCanonicalView("BUSINESS_REPORT_READ", "WORKSPACE_OPS", "BUSINESS_PERFORMANCE_REPORT");
        registerCanonicalView("CATEGORY_READ", "CATEGORIES", "CATEGORY_CATALOG");
        registerCanonicalView("CATEGORY_MANAGE", "CATEGORIES", "CATEGORY_MANAGEMENT");
        registerCanonicalView("CATEGORY_MANAGE", "CATEGORIES", "CATEGORY_CATALOG");
        registerCanonicalView("CATEGORY_CREATE", "CATEGORIES", "CATEGORY_MANAGEMENT");
        registerCanonicalView("CATEGORY_UPDATE", "CATEGORIES", "CATEGORY_MANAGEMENT");
        registerCanonicalView("CATEGORY_DELETE", "CATEGORIES", "CATEGORY_MANAGEMENT");
        registerCanonicalView("FINANCE_VIEW", "FINANCE", "FINANCIAL_REPORT");
        registerCanonicalView("INVENTORY_READ", "INVENTORY", "INVENTORY_OVERVIEW");
        registerCanonicalView("INVENTORY_READ", "INVENTORY", "INVENTORY_REPORT");
        registerCanonicalView("BUSINESS_REPORT_READ", "INVENTORY", "INVENTORY_REPORT");
        registerCanonicalView("STAFF_TRANSFER_REQUEST", "STAFF", "MEMBERSHIP_CHANGE_REQUEST");
        registerCanonicalView("STAFF_PROMOTION_REQUEST", "STAFF", "MEMBERSHIP_CHANGE_REQUEST");
        registerCanonicalView("STAFF_READ", "STAFF", "MEMBERSHIP_DIRECTORY");
        registerCanonicalView("STAFF_MANAGE", "STAFF", "MEMBERSHIP_MANAGEMENT");
        registerCanonicalView("ORDER_CANCEL", "ORDERS", "ORDER_CANCELLATION");
        registerCanonicalView("ORDER_READ", "ORDERS", "ORDER_DIRECTORY");
        registerCanonicalView("ORDER_READ", "ORDERS", "ORDER_RECEIPT");
        registerCanonicalView("ORDER_READ_STORE", "ORDERS", "ORDER_RECEIPT");
        registerCanonicalView("SALES_RETURN_INSPECT", "SALES_RETURNS", "ORDER_RETURN_INSPECTION");
        registerCanonicalView("SALES_RETURN_REQUEST_CREATE", "SALES_RETURNS", "ORDER_RETURN_REQUEST");
        registerCanonicalView("FINANCE_VIEW", "FINANCE", "PAYMENT_DIRECTORY");
        registerCanonicalView("FINANCE_STORE_VIEW", "FINANCE", "PAYMENT_DIRECTORY");
        registerCanonicalView("FINANCE_RECONCILE", "FINANCE", "PAYMENT_RECONCILIATION");
        registerCanonicalView("ORDER_CREATE", "POS", "POS_OPERATION");
        registerCanonicalView("ORDER_PAYMENT_CONFIRM", "POS", "POS_OPERATION");
        registerCanonicalView("ORDER_PAYMENT_CONFIRM_OWN", "POS", "POS_OPERATION");
        registerCanonicalView("PRICING_READ", "PRICING", "PRICE_CATALOG");
        // Dot 4 Commit 1 (V5_145): PRICING_MANAGE sinh cung View legacy.
        registerCanonicalView("PRICING_MANAGE", "PRICING", "PRICE_MANAGEMENT");
        registerCanonicalView("PRICING_MANAGE", "PRICING", "PRICE_CATALOG");
        registerCanonicalView("PRICING_CREATE", "PRICING", "PRICE_MANAGEMENT");
        registerCanonicalView("PRICING_UPDATE", "PRICING", "PRICE_MANAGEMENT");
        registerCanonicalView("PRICING_MERCHANT_UPDATE", "PRICING", "PRICE_MANAGEMENT");
        registerCanonicalView("PRICING_STORE_UPDATE", "PRICING", "PRICE_MANAGEMENT");
        registerCanonicalView("PRODUCT_READ", "PRODUCTS", "PRODUCT_CATALOG");
        // Media Dot 2 Commit 1a (V5_140): PRODUCT_MANAGE sinh cung View legacy.
        registerCanonicalView("PRODUCT_MANAGE", "PRODUCTS", "PRODUCT_MANAGEMENT");
        registerCanonicalView("PRODUCT_MANAGE", "PRODUCTS", "PRODUCT_CATALOG");
        registerCanonicalView("STORE_PRODUCT_CREATE", "PRODUCTS", "PRODUCT_DISTRIBUTION");
        registerCanonicalView("STORE_PRODUCT_UPDATE", "PRODUCTS", "PRODUCT_DISTRIBUTION");
        registerCanonicalView("PRODUCT_CREATE", "PRODUCTS", "PRODUCT_MANAGEMENT");
        registerCanonicalView("PRODUCT_UPDATE", "PRODUCTS", "PRODUCT_MANAGEMENT");
        registerCanonicalView("PRODUCT_DELETE", "PRODUCTS", "PRODUCT_MANAGEMENT");
        registerCanonicalView("STORE_PRODUCT_OVERRIDE", "PRODUCTS", "PRODUCT_STORE_CONFIGURATION");
        registerCanonicalView("STORE_PRODUCT_UPDATE", "PRODUCTS", "PRODUCT_STORE_CONFIGURATION");
        registerCanonicalView("PRODUCT_TEMPLATE_CREATE", "PRODUCTS", "PRODUCT_TEMPLATE_MANAGEMENT");
        registerCanonicalView("PRODUCT_TEMPLATE_UPDATE", "PRODUCTS", "PRODUCT_TEMPLATE_MANAGEMENT");
        registerCanonicalView("PRODUCT_TEMPLATE_DELETE", "PRODUCTS", "PRODUCT_TEMPLATE_MANAGEMENT");
        registerCanonicalView("PROMOTION_READ", "PRICING", "PROMOTION_CATALOG");
        // Dot 5 Commit 1 (V5_147): PROMOTION_MANAGE sinh cung View legacy.
        registerCanonicalView("PROMOTION_MANAGE", "PRICING", "PROMOTION_MANAGEMENT");
        registerCanonicalView("PROMOTION_MANAGE", "PRICING", "PROMOTION_CATALOG");
        registerCanonicalView("PROMOTION_CREATE", "PRICING", "PROMOTION_MANAGEMENT");
        registerCanonicalView("PROMOTION_UPDATE", "PRICING", "PROMOTION_MANAGEMENT");
        registerCanonicalView("PROMOTION_DELETE", "PRICING", "PROMOTION_MANAGEMENT");
        registerCanonicalView("SALES_RETURN_REFUND_APPROVE", "SALES_RETURNS", "REFUND_APPROVAL");
        registerCanonicalView("SALES_REFUND_EXECUTE", "SALES_RETURNS", "REFUND_DISBURSEMENT");
        registerCanonicalView("ORDER_READ_STORE", "SALES_RETURNS", "REFUND_HISTORY");
        registerCanonicalView("FINANCE_VIEW", "SALES_RETURNS", "REFUND_HISTORY");
        registerCanonicalView("SALES_RETURN_REQUEST_CREATE", "SALES_RETURNS", "REFUND_REQUEST");
        registerCanonicalView("ORDER_REFUND", "SALES_RETURNS", "REFUND_REQUEST");
        registerCanonicalView("ROLE_ASSIGN", "ROLES", "ROLE_ASSIGNMENT");
        registerCanonicalView("ROLE_READ", "ROLES", "ROLE_DIRECTORY");
        registerCanonicalView("ROLE_CREATE", "ROLES", "ROLE_MANAGEMENT");
        registerCanonicalView("ROLE_UPDATE", "ROLES", "ROLE_MANAGEMENT");
        registerCanonicalView("ROLE_STATUS_UPDATE", "ROLES", "ROLE_MANAGEMENT");
        registerCanonicalView("BUSINESS_REPORT_READ", "ORDERS", "SALES_REPORT");
        registerCanonicalView("INVENTORY_ADJUST", "STOCK", "STOCK_ADJUSTMENT_MANAGEMENT");
        registerCanonicalView("STOCK_DISPOSAL_APPROVE", "STOCK", "STOCK_DISPOSAL_MANAGEMENT");
        registerCanonicalView("INVENTORY_READ", "STOCK", "STOCK_DOCUMENT_HISTORY");
        registerCanonicalView("INVENTORY_RECEIVE", "STOCK", "STOCK_RECEIPT_MANAGEMENT");
        registerCanonicalView("INVENTORY_TRANSFER", "STOCK", "STOCK_TRANSFER_MANAGEMENT");
        registerCanonicalView("STORE_READ", "STORES", "STORE_DIRECTORY");
        registerCanonicalView("ORDER_CREATE", "POS", "POS_OPERATION");

        registerCanonicalView(
                "ORDER_PAYMENT_CONFIRM", "POS", "POS_OPERATION");

        registerCanonicalView(
                "ORDER_PAYMENT_CONFIRM_OWN", "POS", "POS_OPERATION");
    }

    private static void registerBusinessView(String permission, String viewId) {
        MERCHANT_BUSINESS_VIEWS.put(permission, new String[] { viewId, permission });
    }

    private static void registerCanonicalView(String canonical, String viewId, String legacyAction) {
        CANONICAL_VIEWS.computeIfAbsent(canonical, key -> new ArrayList<>())
                .add(new String[] { viewId, legacyAction });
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

    /**
     * View vận hành nghiệp vụ Merchant/Store; luôn kiểm tra lại qua
     * AuthorizationApi.
     */
    public static List<PermissionView> merchantBusinessPermissionViews() {
        List<PermissionView> views = new ArrayList<>(MERCHANT_BUSINESS_VIEWS.entrySet().stream()
                .map(entry -> new PermissionView(entry.getKey(), entry.getValue()[0], entry.getValue()[1]))
                .toList());
        // Kiểm tra authorizer theo mã canonical đã seed, phát action legacy tương
        // đương.
        CANONICAL_VIEWS.forEach((canonical, viewActions) -> viewActions
                .forEach(viewAction -> views.add(new PermissionView(canonical, viewAction[0], viewAction[1]))));
        return List.copyOf(views);
    }

    /**
     * Kiểm tra nhanh xem Permission có thuộc catalogue vận hành Merchant/Store hay
     * không.
     */
    public static boolean isMerchantBusinessPermission(String permission) {
        return permission != null
                && (MERCHANT_BUSINESS_VIEWS.containsKey(permission) || CANONICAL_VIEWS.containsKey(permission));
    }
}
