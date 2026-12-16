package com.posadvance.platform.accounting.internal.web;

import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.accounting.internal.service.PostingAccountMappingService;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * DEC-ACC-03: API mapping tài khoản ghi sổ. Merchant chỉ từ WorkingContext,
 * không nhận merchantId từ client. Tạo/duyệt là mutation quản trị sổ nên
 * dùng ACCOUNTING_LEDGER_MANAGEMENT, không dùng quyền báo cáo/đối soát.
 */
@RestController
@RequestMapping("/api/v1/accounting/posting-mappings")
@RequiredArgsConstructor
public class PostingAccountMappingController {

    private final PostingAccountMappingService mappings;
    private final CurrentActorContextProvider actors;

    @GetMapping
    @RequirePermission(action = TaxPermissions.ACCOUNTING_LEDGER_MANAGEMENT, resourceType = "ACCOUNTING")
    public List<PostingAccountMappingService.MappingView> list() {
        return mappings.list(requireMerchantScope().merchantId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission(action = TaxPermissions.ACCOUNTING_LEDGER_MANAGEMENT, resourceType = "ACCOUNTING")
    public PostingAccountMappingService.MappingView create(
            @RequestBody PostingAccountMappingService.CreateMapping request) {
        var actor = requireMerchantScope();
        return mappings.createDraft(actor.merchantId(), actor.membershipId(), request);
    }

    @PostMapping("/{id}/approve")
    @RequirePermission(action = TaxPermissions.ACCOUNTING_LEDGER_MANAGEMENT, resourceType = "ACCOUNTING")
    public PostingAccountMappingService.MappingView approve(@PathVariable UUID id) {
        var actor = requireMerchantScope();
        return mappings.approve(actor.merchantId(), id, actor.membershipId());
    }

    @PostMapping("/{id}/retire")
    @RequirePermission(action = TaxPermissions.ACCOUNTING_LEDGER_MANAGEMENT, resourceType = "ACCOUNTING")
    public PostingAccountMappingService.MappingView retire(@PathVariable UUID id) {
        var actor = requireMerchantScope();
        return mappings.retire(actor.merchantId(), id, actor.membershipId());
    }

    /** Mapping là cấu hình cấp Merchant: STORE scope không tạo/duyệt/xem thay Merchant. */
    private com.posadvance.platform.common.context.CurrentActorContext requireMerchantScope() {
        var actor = actors.current();
        if (actor == null || actor.merchantId() == null || actor.merchantId().isBlank()
                || actor.membershipId() == null || actor.membershipId().isBlank()
                || "STORE".equals(actor.membershipScope()) || actor.nativeStore()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Cần WorkingContext cấp Merchant để quản lý mapping ghi sổ");
        }
        return actor;
    }
}
