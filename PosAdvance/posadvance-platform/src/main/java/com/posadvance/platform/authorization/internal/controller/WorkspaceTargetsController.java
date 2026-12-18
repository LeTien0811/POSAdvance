package com.posadvance.platform.authorization.internal.controller;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * WC-03: danh sách đích cho bộ chuyển workspace, tách khỏi WorkingContext để
 * chỉ tải khi mở bộ chuyển. Chỉ trả Merchant/Store ACTIVE nằm trong nhánh
 * quyền của actor (DEC-QA-11): GROUP thấy con trong Group, MERCHANT thấy
 * chính mình và Store của mình, STORE chỉ thấy Store của mình. Actor cấp
 * thấp gọi type cấp cao hơn bị 403; SYSTEM không có ngữ cảnh customer.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/authorization/views/workspace-targets")
public class WorkspaceTargetsController {

    private final CurrentActorContextProvider actors;
    private final OrganizationBranchApi branches;
    private final MerchantQueryApi merchants;
    private final com.posadvance.platform.store.api.StoreQueryApi stores;
    private final com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi workspace;

    public record Target(String type, String id, String name, String merchantId, String merchantName) {
    }

    public record TargetPage(List<Target> items, int page, int size, long totalElements) {
    }

    @GetMapping
    @Transactional(readOnly = true)
    public TargetPage targets(
            @RequestHeader(value = com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam String type,
            @RequestParam(required = false, defaultValue = "") String keyword,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        var actor = actors.current();
        if (actor == null || actor.membershipId() == null || "SYSTEM".equals(actor.membershipScope())) {
            throw denied();
        }
        // Header ngữ cảnh của tab chỉ kiểm tra định dạng, không cản hay
        // lọc lệch danh sách đích: actor ở STORE vẫn mở được bộ chuyển.
        com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders
                .validateFormat(actor, contextType, contextId);
        String normalizedType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        List<Target> all = switch (normalizedType) {
            case "MERCHANT" -> merchantTargets(actor);
            case "STORE" -> storeTargets(actor);
            default -> throw new BusinessException("WORKSPACE_TARGET_TYPE_INVALID", HttpStatus.BAD_REQUEST);
        };
        // So khớp literal contains, không LIKE: % và _ trong keyword là ký tự thường.
        String needle = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        var filtered = all.stream()
                .filter(target -> needle.isEmpty()
                        || (target.name() != null && target.name().toLowerCase(Locale.ROOT).contains(needle))
                        || (target.merchantName() != null
                                && target.merchantName().toLowerCase(Locale.ROOT).contains(needle)))
                .toList();
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        int from = Math.min(safePage * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        return new TargetPage(filtered.subList(from, to), safePage, safeSize, filtered.size());
    }

    private List<Target> merchantTargets(com.posadvance.platform.common.context.CurrentActorContext actor) {
        if ("STORE".equals(actor.membershipScope())) {
            throw denied();
        }
        List<String> merchantIds;
        if ("GROUP".equals(actor.membershipScope())) {
            if (actor.groupId() == null) {
                throw denied();
            }
            // findActiveMerchantIdsInGroup đã lọc Group ACTIVE, binding ACTIVE
            // và Merchant ACTIVE ở module sở hữu.
            merchantIds = branches.findActiveMerchantIdsInGroup(actor.groupId());
        } else if (actor.merchantId() != null) {
            merchantIds = branches.findActiveMerchantBranch(actor.merchantId()).isPresent()
                    ? List.of(actor.merchantId())
                    : List.of();
        } else {
            throw denied();
        }
        var details = merchants.findByIds(merchantIds);
        var result = new ArrayList<Target>();
        for (String id : merchantIds) {
            var detail = details.get(id);
            if (detail != null && detail.isActive()) {
                result.add(new Target("MERCHANT", id, detail.displayName(), id, detail.displayName()));
            }
        }
        return result;
    }

    private List<Target> storeTargets(com.posadvance.platform.common.context.CurrentActorContext actor) {
        var result = new ArrayList<Target>();
        if ("STORE".equals(actor.membershipScope())) {
            if (actor.storeId() != null
                    && branches.findActiveStoreBranch(actor.storeId()).isPresent()) {
                String merchantName = actor.merchantId() == null ? null
                        : merchants.findById(actor.merchantId())
                                .map(com.posadvance.platform.merchant.api.dto.MerchantSummaryDto::displayName)
                                .orElse(null);
                stores.findStoreById(actor.storeId()).ifPresent(store -> result
                        .add(new Target("STORE", store.storeId(), store.storeName(), actor.merchantId(),
                                merchantName)));
            }
            return result;
        }
        List<String> merchantIds;
        if ("GROUP".equals(actor.membershipScope())) {
            if (actor.groupId() == null) {
                throw denied();
            }
            merchantIds = branches.findActiveMerchantIdsInGroup(actor.groupId());
        } else if (actor.merchantId() != null) {
            merchantIds = List.of(actor.merchantId());
        } else {
            throw denied();
        }
        var merchantDetails = merchants.findByIds(merchantIds);
        for (String merchantId : merchantIds) {
            // MERCHANT actor chỉ thấy Store mình được xem; GROUP kế thừa nhánh con.
            List<String> storeIds = "GROUP".equals(actor.membershipScope())
                    ? branches.findActiveStoreIdsInMerchant(merchantId)
                    : workspace.visibleStoreIds(actor).stream()
                            .filter(id -> branches.findActiveStoreBranch(id)
                                    .filter(branch -> merchantId.equals(branch.merchantId())).isPresent())
                            .toList();
            var details = stores.findStoresByIds(storeIds);
            String merchantName = merchantDetails.containsKey(merchantId)
                    ? merchantDetails.get(merchantId).displayName()
                    : null;
            for (String id : storeIds) {
                var detail = details.get(id);
                if (detail != null) {
                    result.add(new Target("STORE", id, detail.storeName(), merchantId, merchantName));
                }
            }
        }
        return result;
    }

    private BusinessException denied() {
        return new BusinessException("WORKSPACE_TARGET_SCOPE_DENIED", HttpStatus.FORBIDDEN);
    }
}
