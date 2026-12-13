package com.posadvance.platform.merchant.internal.controller;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/v1/merchants")
@RequiredArgsConstructor
public class MerchantQueryController {
    private final MerchantQueryApi merchants;
    private final CurrentActorContextProvider actors;
    private final WorkspaceAccessApi access;
    private final com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi branches;

    public record CurrentMerchant(String merchantId, String displayName) { }

    /** Danh sách workspace hiện hành của chính người đang đăng nhập. */
    @GetMapping("/workspaces")
    public List<CurrentMerchant> currentWorkspaces() {
        var actor = actors.current();
        if (actor == null) throw new BusinessException("MERCHANT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        if ("GROUP".equals(actor.membershipScope())) {
            return branches.findActiveMerchantIdsInGroup(actor.groupId()).stream()
                    .flatMap(id -> merchants.findById(id).stream())
                    .filter(MerchantSummaryDto::isActive)
                    .map(merchant -> new CurrentMerchant(merchant.merchantId(), merchant.displayName())).toList();
        }
        access.requireMerchant(actor, actor.merchantId(), false);
        var merchant = merchants.findById(actor.merchantId())
                .orElseThrow(() -> new BusinessException("MERCHANT_NOT_FOUND", HttpStatus.NOT_FOUND));
        return List.of(new CurrentMerchant(merchant.merchantId(), merchant.displayName()));
    }

    @GetMapping("/{merchantId}")
    @RequirePermission(action = "MERCHANT_DIRECTORY", resourceType = "MERCHANT", resourceIdParam = "merchantId")
    public MerchantSummaryDto detail(@PathVariable String merchantId) {
        access.requireMerchant(actors.current(), merchantId, false);
        return merchants.findById(merchantId)
                .orElseThrow(() -> new BusinessException("MERCHANT_NOT_FOUND", HttpStatus.NOT_FOUND));
    }
}
