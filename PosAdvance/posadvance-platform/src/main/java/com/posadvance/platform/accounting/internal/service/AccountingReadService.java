package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.internal.entity.JournalEntry;
import com.posadvance.platform.accounting.internal.enums.JournalEntryStatus;
import com.posadvance.platform.accounting.internal.repository.AccountRepository;
import com.posadvance.platform.accounting.internal.repository.ChartOfAccountsRepository;
import com.posadvance.platform.accounting.internal.repository.JournalEntryReadRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Đọc sổ kế toán (WP-08): chỉ đọc, không sửa bút toán đã ghi sổ.
 * Mọi truy vấn khóa theo merchantId từ WorkingContext phía server.
 */
@Service
@Transactional(readOnly = true)
public class AccountingReadService {

    private final JournalEntryReadRepository journals;
    private final ChartOfAccountsRepository charts;
    private final AccountRepository accounts;

    public AccountingReadService(JournalEntryReadRepository journals,
                                 ChartOfAccountsRepository charts,
                                 AccountRepository accounts) {
        this.journals = journals;
        this.charts = charts;
        this.accounts = accounts;
    }

    public record JournalSummary(UUID id, String entryNumber, String entryType, String status,
                                 LocalDate entryDate, String storeId) {}

    public record JournalLineView(int lineNumber, UUID accountId, String accountCode,
                                  String accountName, BigDecimal debitAmount,
                                  BigDecimal creditAmount, String currencyCode,
                                  String description) {}

    public record JournalDetail(UUID id, String entryNumber, String entryType, String status,
                                LocalDate entryDate, String storeId,
                                BigDecimal totalDebit, BigDecimal totalCredit,
                                List<JournalLineView> lines) {}

    public record AccountView(UUID id, String code, String name) {}

    public Page<JournalSummary> list(String merchantId, JournalEntryStatus status,
                                     LocalDate fromDate, LocalDate toDate, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        return journals.search(merchantId, status, fromDate, toDate,
                        PageRequest.of(Math.max(page, 0), safeSize))
                .map(this::summary);
    }

    public JournalDetail detail(String merchantId, UUID id) {
        JournalEntry entry = journals.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Không tìm thấy bút toán trong phạm vi Merchant hiện tại"));
        List<JournalLineView> lines = entry.getLines().stream().map(line -> {
            var account = accounts.findByIdAndMerchantId(line.getAccountId(), merchantId).orElse(null);
            return new JournalLineView(line.getLineNumber(), line.getAccountId(),
                    account != null ? account.getCode() : null,
                    account != null ? account.getName() : null,
                    line.getDebitAmount(), line.getCreditAmount(),
                    line.getCurrencyCode(), line.getDescription());
        }).toList();
        BigDecimal debit = lines.stream().map(JournalLineView::debitAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credit = lines.stream().map(JournalLineView::creditAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new JournalDetail(entry.getId(), entry.getEntryNumber(),
                String.valueOf(entry.getEntryType()), String.valueOf(entry.getStatus()),
                entry.getEntryDate(), entry.getStoreId(), debit, credit, lines);
    }

    /** Hệ thống tài khoản của Merchant: danh sách tài khoản thuộc COA của Merchant. */
    public Map<String, Object> chartOfAccounts(String merchantId) {
        var chart = charts.findByMerchantId(merchantId).orElse(null);
        if (chart == null) {
            return Map.of("merchantId", merchantId, "configured", false, "accounts", List.of());
        }
        List<AccountView> views = accounts.findAllByChartOfAccountsId(chart.getId()).stream()
                .map(a -> new AccountView(a.getId(), a.getCode(), a.getName()))
                .toList();
        return Map.of("merchantId", merchantId, "configured", true,
                "chartOfAccountsId", chart.getId(), "accounts", views);
    }

    private JournalSummary summary(JournalEntry entry) {
        return new JournalSummary(entry.getId(), entry.getEntryNumber(),
                String.valueOf(entry.getEntryType()), String.valueOf(entry.getStatus()),
                entry.getEntryDate(), entry.getStoreId());
    }
}
