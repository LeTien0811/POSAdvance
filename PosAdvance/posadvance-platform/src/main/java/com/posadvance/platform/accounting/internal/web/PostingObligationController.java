package com.posadvance.platform.accounting.internal.web;

import com.posadvance.platform.accounting.api.SalesPostingApi;
import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.accounting.internal.service.PostingObligationReadService;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * DEC-AUTH-11: đối soát và thử lại nghĩa vụ ghi sổ. Merchant từ
 * WorkingContext, không nhận merchantId từ client. Đọc danh sách/chi tiết
 * dùng ACCOUNTING_RECONCILIATION; mutation thử lại dùng
 * ACCOUNTING_POSTING_RETRY (không dùng ACCOUNTING_REPORT cho mutation),
 * chỉ ghi sổ từ snapshot đã persist, không vượt kiểm soát kỳ kế toán
 * (PostingService vẫn chặn kỳ đóng).
 */
@RestController
@RequestMapping("/api/v1/accounting/posting-obligations")
public class PostingObligationController {

    private final SalesPostingApi posting;
    private final PostingObligationReadService reads;
    private final CurrentActorContextProvider actors;

    public PostingObligationController(SalesPostingApi posting,
                                       PostingObligationReadService reads,
                                       CurrentActorContextProvider actors) {
        this.posting = posting;
        this.reads = reads;
        this.actors = actors;
    }

    @GetMapping
    @RequirePermission(action = TaxPermissions.ACCOUNTING_RECONCILIATION, resourceType = "ACCOUNTING")
    public Page<PostingObligationReadService.ObligationSummary> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String sourceType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return reads.list(actors.current().merchantId(), status, sourceType, page, size);
    }

    @GetMapping("/{id}")
    @RequirePermission(action = TaxPermissions.ACCOUNTING_RECONCILIATION, resourceType = "ACCOUNTING")
    public PostingObligationReadService.ObligationDetail detail(@PathVariable UUID id) {
        return reads.detail(actors.current().merchantId(), id);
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
