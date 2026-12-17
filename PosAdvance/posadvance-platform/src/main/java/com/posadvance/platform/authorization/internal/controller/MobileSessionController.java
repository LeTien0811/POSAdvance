package com.posadvance.platform.authorization.internal.controller;

import com.posadvance.platform.common.exception.BusinessException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A2/A3/A4 cho Mobile, tái dùng nguyên WorkspaceViewController (actor, tenant,
 * permission và View/Action đã xác thực phía Backend) — không tạo logic song
 * song.
 *
 * <p>
 * WorkingContext vẫn truyền bằng header X-Merchant-Id / X-Store-Id /
 * X-Membership-Domain / X-Membership-Id và được CurrentActorContextProvider
 * xác minh lại ở mọi request; client không tự khai tenant để lấy dữ liệu.
 * Đổi context: app gửi header mới kèm POST /working-context để Backend xác
 * nhận context đó thuộc về actor, rồi clear state cũ và nạp lại /me.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/mobile/me")
public class MobileSessionController {
    private final WorkspaceViewController workspaceViews;

    public record WorkingContextRequest(String merchantId, String storeId, String membershipDomain) {
    }

    public record MobileMe(
            String subjectId,
            String membershipId,
            String membershipType,
            String membershipScope,
            String membershipDomain,
            String groupId,
            String merchantId,
            String storeId,
            boolean owner,
            List<WorkspaceViewController.StoreChoice> stores,
            List<WorkspaceViewController.View> views,
            List<String> allowedFeatureIds,
            Map<String, String> contextHeaders) {
    }

    /**
     * A2 + A4: phiên hiện tại, lựa chọn Store, View/Action và feature id cho
     * navigation mobile.
     */
    @GetMapping
    @Transactional(readOnly = true)
    public MobileMe me(@RequestParam(required = false) String storeId) {
        return toMobileMe(workspaceViews.resolve(storeId));
    }

    /**
     * A3: xác nhận WorkingContext app muốn chuyển tới. Header của request này
     * đã được xác minh thành actor; body phải khớp actor đó, lệch là 403 —
     * không cho phép chọn Merchant/Store ngoài quyền bằng cách khai trong body.
     */
    @PostMapping("/working-context")
    @Transactional(readOnly = true)
    public MobileMe switchWorkingContext(@RequestBody WorkingContextRequest request) {
        if (request == null) {
            throw denied();
        }
        var resolved = workspaceViews.resolve(request.storeId());
        if (request.merchantId() != null && !Objects.equals(request.merchantId(), resolved.merchantId())) {
            throw denied();
        }
        // Store đích phải nằm trong danh sách Store actor được thấy (visibleStoreIds
        // đã lọc theo Merchant + assignment). resolve() mới chỉ kiểm tra Store thuộc
        // Merchant, chưa đủ cho actor Merchant-scope không được gán Store đó.
        if (request.storeId() != null && resolved.stores() != null
                && resolved.stores().stream().noneMatch(s -> request.storeId().equals(s.storeId()))) {
            throw denied();
        }
        if (request.membershipDomain() != null && resolved.membershipDomain() != null
                && !request.membershipDomain().equals(resolved.membershipDomain().name())) {
            throw denied();
        }
        return toMobileMe(resolved);
    }

    /**
     * A5: kiểm tra phiên còn sống; 401 do Gateway, 403 do Backend khi thiếu
     * quyền/context.
     */
    @GetMapping("/session")
    @Transactional(readOnly = true)
    public Map<String, Object> session() {
        var resolved = workspaceViews.resolve(null);
        // Không dùng String.valueOf: null phải là JSON null, không phải chuỗi "null"
        // (client có thể gửi lại "null" làm tenant header).
        var out = new java.util.LinkedHashMap<String, Object>();
        out.put("authenticated", true);
        out.put("subjectId", resolved.subjectId());
        out.put("membershipId", resolved.membershipId());
        out.put("merchantId", resolved.merchantId());
        out.put("storeId", resolved.storeId());
        return out;
    }

    private MobileMe toMobileMe(WorkspaceViewController.WorkspaceViews resolved) {
        var headers = new java.util.LinkedHashMap<String, String>();
        if (resolved.merchantId() != null) {
            headers.put("X-Merchant-Id", resolved.merchantId());
        }
        if (resolved.storeId() != null) {
            headers.put("X-Store-Id", resolved.storeId());
        }
        if (resolved.membershipId() != null) {
            headers.put("X-Membership-Id", resolved.membershipId());
        }
        if (resolved.membershipDomain() != null) {
            headers.put("X-Membership-Domain", resolved.membershipDomain().name());
        }
        return new MobileMe(
                resolved.subjectId(),
                resolved.membershipId(),
                resolved.membershipType(),
                resolved.membershipScope(),
                resolved.membershipDomain() == null ? null : resolved.membershipDomain().name(),
                resolved.groupId(),
                resolved.merchantId(),
                resolved.storeId(),
                resolved.owner(),
                resolved.stores(),
                resolved.views(),
                allowedFeatureIds(resolved.views()),
                Map.copyOf(headers));
    }

    // View id Backend là UPPERCASE (PRODUCTS/POS/FINANCE...), Mobile nav dùng
    // kebab-case. Map tại Backend để allowedFeatureIds khớp navigation_catalog;
    // customer-debt/work-queue suy từ action thật, không cấp theo view chung.
    static List<String> allowedFeatureIds(List<WorkspaceViewController.View> views) {
        var map = Map.ofEntries(
                Map.entry("PRODUCTS", "products"), Map.entry("POS", "pos"),
                Map.entry("ORDERS", "orders"), Map.entry("CATEGORIES", "categories"),
                Map.entry("PRICING", "pricing"), Map.entry("INVENTORY", "inventory"),
                Map.entry("STOCK", "inventory"), Map.entry("FINANCE", "finance"),
                Map.entry("CUSTOMERS", "customers"), Map.entry("STAFF", "staff"),
                Map.entry("ROLES", "staff"), Map.entry("STORES", "stores"),
                Map.entry("POLICIES", "policies"), Map.entry("ACCOUNTING", "tax"),
                Map.entry("MERCHANT_SETTINGS", "settings"), Map.entry("KPI", "targets"),
                Map.entry("WORKSPACE_OPS", "dashboard"), Map.entry("CASH_SHIFTS", "finance"),
                Map.entry("SALES_RETURNS", "orders"), Map.entry("SUPPLIERS", "inventory"));
        var out = new java.util.LinkedHashSet<String>();
        for (var v : views) {
            var f = map.get(v.id());
            if (f != null)
                out.add(f);
            if (v.actions() != null && v.actions().contains("PAYMENT_DIRECTORY"))
                out.add("customer-debt");
            if (v.actions() != null && v.actions().contains("ACCOUNTING_RECONCILIATION"))
                out.add("work-queue");
        }
        if (!out.isEmpty())
            out.add("dashboard");
        return List.copyOf(out);
    }

    private BusinessException denied() {
        return new BusinessException("WORKING_CONTEXT_SWITCH_DENIED", HttpStatus.FORBIDDEN);
    }
}
