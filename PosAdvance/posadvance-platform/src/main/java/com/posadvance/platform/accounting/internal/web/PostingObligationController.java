package com.posadvance.platform.accounting.internal.web;

import com.posadvance.platform.accounting.api.SalesPostingApi;
import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * DEC-AUTH-11: thử lại nghĩa vụ ghi sổ. Merchant từ WorkingContext,
 * quyền ACCOUNTING_POSTING_RETRY (không dùng ACCOUNTING_REPORT cho mutation),
 * chỉ ghi sổ từ snapshot đã persist, không vượt kiểm soát kỳ kế toán
 * (PostingService vẫn chặn kỳ đóng).
 */
@RestController
@RequestMapping("/api/v1/accounting/posting-obligations")
public class PostingObligationController {

    private final SalesPostingApi posting;
    private final CurrentActorContextProvider actors;

    public PostingObligationController(SalesPostingApi posting,
                                       CurrentActorContextProvider actors) {
        this.posting = posting;
        this.actors = actors;
    }

    @PostMapping("/{id}/retry")
    @RequirePermission(action = TaxPermissions.ACCOUNTING_POSTING_RETRY, resourceType = "ACCOUNTING")
    public Map<String, Object> retry(@PathVariable UUID id) {
        var actor = actors.current();
        String status = posting.retryObligation(actor.merchantId(), id, actor.membershipId());
        if (status == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy nghĩa vụ ghi sổ");
        }
        return Map.of("id", id.toString(), "status", status);
    }
}
