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
        return mappings.list(actors.current().merchantId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePermission(action = TaxPermissions.ACCOUNTING_LEDGER_MANAGEMENT, resourceType = "ACCOUNTING")
    public PostingAccountMappingService.MappingView create(
            @RequestBody PostingAccountMappingService.CreateMapping request) {
        return mappings.createDraft(actors.current().merchantId(), request);
    }

    @PostMapping("/{id}/approve")
    @RequirePermission(action = TaxPermissions.ACCOUNTING_LEDGER_MANAGEMENT, resourceType = "ACCOUNTING")
    public PostingAccountMappingService.MappingView approve(@PathVariable UUID id) {
        var actor = actors.current();
        return mappings.approve(actor.merchantId(), id, actor.membershipId());
    }
}
