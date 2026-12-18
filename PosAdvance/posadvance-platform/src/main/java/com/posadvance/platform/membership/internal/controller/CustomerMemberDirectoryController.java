package com.posadvance.platform.membership.internal.controller;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.membership.api.dto.SystemMemberDirectoryRow;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thư mục member phía customer (MEM-15). Dùng hàm directory() dùng chung;
 * scope ép từ actor WorkingContext (group/merchant/store của chính actor),
 * không nhận spaceId từ client nên không có đường IDOR sửa mã tổ chức.
 * Permission MEMBER_READ/MANAGE, giữ MEMBERSHIP_DIRECTORY chuyển tiếp.
 * Kế thừa DEC-QA-11: actor cấp cha xem working space của cấp cha; mở rộng
 * xuống Merchant/Store trực thuộc cần danh sách tổ chức con từ module sở
 * hữu, bổ sung ở đợt WorkingContext.
 */
@RestController
@RequestMapping("/api/v1/members/directory")
@RequiredArgsConstructor
public class CustomerMemberDirectoryController {
    private final MemberQueryApi members;
    private final CurrentActorContextProvider actors;
    private final com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi branches;

    @GetMapping
    @RequirePermission(action = "MEMBER_READ,MEMBER_MANAGE,MEMBERSHIP_DIRECTORY", resourceType = "MEMBERSHIP")
    public Page<SystemMemberDirectoryRow> search(
            @RequestHeader(value = com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders.TYPE_HEADER, required = false) String contextType,
            @RequestHeader(value = com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders.ID_HEADER, required = false) String contextId,
            @RequestParam(defaultValue = "ALL") String level,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "name") String sort,
            @RequestParam(defaultValue = "asc") String direction,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var actor = actors.current();
        if (actor == null || "SYSTEM".equals(actor.membershipScope())) {
            throw new BusinessException("MEMBER_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
        }
        // Ngữ cảnh đã xác thực từ header là nguồn quyết định duy nhất;
        // không nhận scope/merchantId/storeId/spaceId từ query param (tham
        // số lạ bị bỏ qua) nên không có IDOR phụ. Bộ lọc level/keyword/status
        // chỉ giao (AND) với cây con của đích trong truy vấn directory().
        var context = com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders
                .resolve(actor, contextType, contextId, branches);
        Set<String> scopedSpaceIds = new HashSet<>();
        if (context.headerPresent()) {
            // Mở rộng xuống cây con của đích theo DEC-QA-11 qua module sở hữu.
            switch (context.contextType()) {
                case "GROUP" -> {
                    scopedSpaceIds.add(context.groupId());
                    for (String merchantId : branches.findActiveMerchantIdsInGroup(context.groupId())) {
                        scopedSpaceIds.add(merchantId);
                        scopedSpaceIds.addAll(branches.findActiveStoreIdsInMerchant(merchantId));
                    }
                }
                case "MERCHANT" -> {
                    scopedSpaceIds.add(context.merchantId());
                    scopedSpaceIds.addAll(branches.findActiveStoreIdsInMerchant(context.merchantId()));
                }
                case "STORE" -> scopedSpaceIds.add(context.storeId());
                default -> throw new BusinessException("MEMBER_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
            }
        } else {
            if (actor.groupId() != null && !actor.groupId().isBlank()) {
                scopedSpaceIds.add(actor.groupId());
            }
            if (actor.merchantId() != null && !actor.merchantId().isBlank()) {
                scopedSpaceIds.add(actor.merchantId());
            }
            if (actor.storeId() != null && !actor.storeId().isBlank()) {
                scopedSpaceIds.add(actor.storeId());
            }
        }
        String normalizedLevel = level == null ? "ALL" : level.trim().toUpperCase();
        if (!Set.of("ALL", "GROUP", "MERCHANT", "STORE").contains(normalizedLevel)) {
            throw new BusinessException("MEMBER_LEVEL_INVALID", HttpStatus.BAD_REQUEST);
        }
        String normalizedSort = sort == null ? "name" : sort.trim().toLowerCase();
        if (!Set.of("group", "merchant", "store", "status", "name").contains(normalizedSort)) {
            throw new BusinessException("MEMBER_SORT_INVALID", HttpStatus.BAD_REQUEST);
        }
        var pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)));
        return members.directory(scopedSpaceIds,
                "ALL".equals(normalizedLevel) ? null : normalizedLevel, keyword,
                status == null || status.isBlank() ? null : status.trim().toUpperCase(),
                normalizedSort, !"desc".equalsIgnoreCase(direction), pageable);
    }
}
