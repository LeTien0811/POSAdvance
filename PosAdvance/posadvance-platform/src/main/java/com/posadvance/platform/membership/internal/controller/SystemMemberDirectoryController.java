package com.posadvance.platform.membership.internal.controller;

import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.dto.SystemMemberDirectoryRow;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thư mục member phẳng cấp hệ thống cho System Portal.
 * Module boundary: membership sở hữu query phân trang; tên Group/Merchant/
 * Store/role lấy batch qua Query API của module sở hữu, không join xuyên
 * schema và không N+1. Sắp xếp group/merchant/store theo cấp rồi mã tổ
 * chức trong membership vì tên tổ chức thuộc module khác; tên chỉ để hiển thị.
 */
@RestController
@RequestMapping("/api/v1/system/members")
@RequiredArgsConstructor
public class SystemMemberDirectoryController {
    private final MemberQueryApi members;
    private final GroupQueryApi groups;
    private final MerchantQueryApi merchants;
    private final MerchantStoreAssignmentApi storeBindings;
    private final StoreQueryApi stores;
    private final BusinessRoleQueryApi roles;
    private final CurrentActorContextProvider actors;

    public record MemberDirectoryItem(String memberId, String displayName, String email,
            String level, String groupId, String groupName, String merchantId, String merchantName,
            String storeId, String storeName, List<String> roleNames, String status) {
    }

    @GetMapping
    @RequirePermission(action = "SYSTEM_MEMBER_READ,SYSTEM_MEMBER_MANAGE,SYSTEM_ACCESS_MANAGE", resourceType = "SYSTEM_MEMBER")
    public Page<MemberDirectoryItem> search(@RequestParam(defaultValue = "ALL") String level,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "group") String sort,
            @RequestParam(defaultValue = "asc") String direction,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var actor = actors.current();
        if (actor == null || !"SYSTEM".equals(actor.membershipScope())) {
            throw new BusinessException("SYSTEM_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
        }
        String normalizedLevel = level == null ? "ALL" : level.trim().toUpperCase();
        if (!Set.of("ALL", "GROUP", "MERCHANT", "STORE").contains(normalizedLevel)) {
            throw new BusinessException("MEMBER_LEVEL_INVALID", HttpStatus.BAD_REQUEST);
        }
        String normalizedSort = sort == null ? "group" : sort.trim().toLowerCase();
        if (!Set.of("group", "merchant", "store", "status", "name").contains(normalizedSort)) {
            throw new BusinessException("MEMBER_SORT_INVALID", HttpStatus.BAD_REQUEST);
        }
        var pageable = PageRequest.of(Math.max(0, page), Math.max(1, Math.min(size, 100)));
        Page<SystemMemberDirectoryRow> rows = members.systemDirectory(
                "ALL".equals(normalizedLevel) ? null : normalizedLevel, keyword,
                status == null || status.isBlank() ? null : status.trim().toUpperCase(),
                normalizedSort, !"desc".equalsIgnoreCase(direction), pageable);

        Set<String> groupIds = new HashSet<>();
        Set<String> merchantIds = new HashSet<>();
        Set<String> storeIds = new HashSet<>();
        Set<String> roleIds = new HashSet<>();
        for (var row : rows.getContent()) {
            roleIds.add(row.roleId());
            switch (row.level()) {
                case "GROUP" -> groupIds.add(row.workingSpaceId());
                case "MERCHANT" -> merchantIds.add(row.workingSpaceId());
                case "STORE" -> storeIds.add(row.workingSpaceId());
                default -> { }
            }
        }
        var bindings = storeBindings.findActiveAssignmentsByStoreIds(storeIds);
        bindings.values().forEach(binding -> merchantIds.add(binding.merchantId()));
        Map<String, String> groupByMerchant = merchants.findGroupIdsByMerchantIds(merchantIds);
        groupIds.addAll(groupByMerchant.values());
        Map<String, String> groupNames = new HashMap<>();
        groups.findByIds(groupIds).forEach(group -> groupNames.put(group.groupId(), group.name()));
        Map<String, String> merchantNames = new HashMap<>();
        merchants.findByIds(merchantIds).forEach((id, merchant) -> merchantNames.put(id, merchant.displayName()));
        Map<String, String> storeNames = new HashMap<>();
        stores.findStoresByIds(storeIds).forEach((id, store) -> storeNames.put(id, store.storeName()));
        Map<String, String> roleNames = roles.findNamesByIds(roleIds);

        return rows.map(row -> {
            String groupId = null;
            String merchantId = null;
            String storeId = null;
            switch (row.level()) {
                case "GROUP" -> groupId = row.workingSpaceId();
                case "MERCHANT" -> {
                    merchantId = row.workingSpaceId();
                    groupId = groupByMerchant.get(merchantId);
                }
                case "STORE" -> {
                    storeId = row.workingSpaceId();
                    var binding = bindings.get(storeId);
                    merchantId = binding == null ? null : binding.merchantId();
                    groupId = merchantId == null ? null : groupByMerchant.get(merchantId);
                }
                default -> { }
            }
            String roleName = roleNames.get(row.roleId());
            return new MemberDirectoryItem(row.memberId(), row.displayName(), row.email(), row.level(),
                    groupId, groupNames.get(groupId), merchantId, merchantNames.get(merchantId),
                    storeId, storeNames.get(storeId),
                    roleName == null ? List.of() : List.of(roleName), row.status());
        });
    }
}
