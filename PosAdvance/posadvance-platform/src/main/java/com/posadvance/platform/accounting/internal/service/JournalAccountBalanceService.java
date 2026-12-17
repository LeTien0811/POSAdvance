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

    @Override
    @Transactional(readOnly = true)
    public java.util.List<VatOutputAccount> vatOutputAccountsEffective(
            String merchantId, java.time.LocalDate from, java.time.LocalDate toExclusive) {
        // Liệt kê mapping chồng lấn toàn kỳ + chọn mapping thắng từng đoạn
        // trong Accounting; caller không tự suy từ hai mốc đầu/cuối kỳ.
        return mappings.mappingsEffectiveWithin(merchantId, from, toExclusive).stream()
                .map(m -> new VatOutputAccount(m.vatOutputAccount(), m.policyVersion()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AccountMovement netCreditForAccounts(String merchantId,
            java.util.Collection<String> accountCodes,
            java.time.LocalDate from, java.time.LocalDate toExclusive) {
        // Phân biệt mã, bỏ null/rỗng; tập rỗng không truy vấn.
        var codes = accountCodes == null ? java.util.List.<String>of()
                : accountCodes.stream()
                        .filter(c -> c != null && !c.isBlank())
                        .map(String::trim).distinct().toList();
        if (codes.isEmpty()) {
            return new AccountMovement(BigDecimal.ZERO, 0);
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(codes.size(), "?"));
        var args = new java.util.ArrayList<Object>();
        args.add(merchantId);
        args.add(merchantId);
        args.addAll(codes);
        args.add(Date.valueOf(from));
        args.add(Date.valueOf(toExclusive));
        // Một truy vấn cho toàn bộ tập tài khoản: COUNT(DISTINCT e.id) nên
        // bút toán có dòng trên nhiều tài khoản VAT chỉ đếm một lần; mỗi
        // dòng sổ thuộc đúng một tài khoản nên tổng Có ròng không nhân đôi.
        var row = jdbc.queryForMap("""
                SELECT COALESCE(SUM(l.credit_amount - l.debit_amount), 0) AS net_credit,
                       COUNT(DISTINCT e.id) AS entry_count
                FROM accounting_schema.journal_entries e
                JOIN accounting_schema.journal_lines l ON l.journal_entry_id = e.id
                JOIN accounting_schema.accounts a ON a.id = l.account_id
                WHERE e.merchant_id = ? AND l.merchant_id = ?
                  AND a.code IN (%s)
                  AND e.status = 'POSTED'
                  AND e.entry_date >= ? AND e.entry_date < ?
                """.formatted(placeholders), args.toArray());
        BigDecimal netCredit = (BigDecimal) row.get("net_credit");
        long entries = ((Number) row.get("entry_count")).longValue();
        return new AccountMovement(netCredit == null ? BigDecimal.ZERO : netCredit, entries);
    }
}
