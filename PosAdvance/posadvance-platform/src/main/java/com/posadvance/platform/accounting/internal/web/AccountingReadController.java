package com.posadvance.platform.accounting.internal.web;

import com.posadvance.platform.accounting.api.tax.TaxPermissions;
import com.posadvance.platform.accounting.internal.enums.JournalEntryStatus;
import com.posadvance.platform.accounting.internal.service.AccountingReadService;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.RequirePermission;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API đọc sổ kế toán (WP-08). Merchant lấy từ WorkingContext đã xác minh,
 * không nhận merchantId từ client. Không có endpoint sửa/xóa bút toán.
 */
@RestController
@RequestMapping("/api/v1/accounting")
public class AccountingReadController {

    private final AccountingReadService service;
    private final CurrentActorContextProvider actors;

    public AccountingReadController(AccountingReadService service,
                                    CurrentActorContextProvider actors) {
        this.service = service;
        this.actors = actors;
    }

    @GetMapping("/journal-entries")
    @RequirePermission(action = TaxPermissions.ACCOUNTING_REPORT, resourceType = "ACCOUNTING")
    public Page<AccountingReadService.JournalSummary> journalEntries(
            @RequestParam(required = false) JournalEntryStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(actors.current().merchantId(), status, fromDate, toDate, page, size);
    }

    @GetMapping("/journal-entries/{id}")
    @RequirePermission(action = TaxPermissions.ACCOUNTING_REPORT, resourceType = "ACCOUNTING")
    public AccountingReadService.JournalDetail journalEntry(@PathVariable UUID id) {
        return service.detail(actors.current().merchantId(), id);
    }

    @GetMapping("/chart-of-accounts")
    @RequirePermission(action = TaxPermissions.ACCOUNTING_REPORT, resourceType = "ACCOUNTING")
    public Map<String, Object> chartOfAccounts() {
        return service.chartOfAccounts(actors.current().merchantId());
    }
}
