package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.JournalAccountBalanceApi;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;

/**
 * Hiện thực đọc phát sinh tài khoản trong module Accounting.
 * SQL trên accounting_schema.* chỉ nằm tại đây; caller bên ngoài dùng
 * {@link JournalAccountBalanceApi}. Khóa merchant ở cả journal_entries
 * và journal_lines để không rò rỉ chéo tenant.
 */
@Service
@RequiredArgsConstructor
public class JournalAccountBalanceService implements JournalAccountBalanceApi {

    private final JdbcTemplate jdbc;
    // Mapping tài khoản versioned (DEC-ACC-03) trong cùng module Accounting.
    private final SalesPostingAccountMappingResolver mappings;

    @Override
    @Transactional(readOnly = true)
    public AccountMovement netCredit(String merchantId, String accountCode,
                                     java.time.LocalDate from, java.time.LocalDate toExclusive) {
        var row = jdbc.queryForMap("""
                SELECT COALESCE(SUM(l.credit_amount - l.debit_amount), 0) AS net_credit,
                       COUNT(DISTINCT e.id) AS entry_count
                FROM accounting_schema.journal_entries e
                JOIN accounting_schema.journal_lines l ON l.journal_entry_id = e.id
                JOIN accounting_schema.accounts a ON a.id = l.account_id
                WHERE e.merchant_id = ? AND l.merchant_id = ?
                  AND a.code = ?
                  AND e.status = 'POSTED'
                  AND e.entry_date >= ? AND e.entry_date < ?
                """, merchantId, merchantId, accountCode,
                Date.valueOf(from), Date.valueOf(toExclusive));
        BigDecimal netCredit = (BigDecimal) row.get("net_credit");
        long entries = ((Number) row.get("entry_count")).longValue();
        return new AccountMovement(netCredit == null ? BigDecimal.ZERO : netCredit, entries);
    }

    @Override
    @Transactional(readOnly = true)
    public VatOutputAccount vatOutputAccount(String merchantId, java.time.LocalDate asOf) {
        var mapping = mappings.resolve(merchantId, asOf);
        return new VatOutputAccount(mapping.vatOutputAccount(), mapping.policyVersion());
    }
}
