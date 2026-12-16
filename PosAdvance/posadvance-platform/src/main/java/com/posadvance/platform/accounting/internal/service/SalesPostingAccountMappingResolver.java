package com.posadvance.platform.accounting.internal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * DEC-ACC-03: đọc mapping tài khoản bán hàng đã APPROVED theo Merchant,
 * phiên bản và ngày ghi nhận. Chưa cấu hình thì giữ mapping giới hạn hiện
 * tại (1111/1121/5111/33311) để không đổi hành vi đang chạy; dòng DRAFT
 * không bao giờ được dùng ghi sổ.
 */
@Component
@RequiredArgsConstructor
public class SalesPostingAccountMappingResolver {

    public record Mapping(String policyVersion, String cashAccount,
                          String bankAccount, String revenueAccount,
                          String vatOutputAccount, String cogsAccount,
                          String inventoryAccount) {
        public String settlementAccount(boolean cashPayment) {
            return cashPayment ? cashAccount : bankAccount;
        }
    }

    static final Mapping DEFAULT_MAPPING =
            new Mapping(null, "1111", "1121", "5111", "33311", "632", "1561");

    private final JdbcTemplate jdbcTemplate;

    /** Mapping hiệu lực tại ngày ghi nhận; mới nhất theo effective_from. */
    public Mapping resolve(String merchantId, LocalDate recognitionDate) {
        var rows = jdbcTemplate.query("""
                SELECT policy_version, cash_account_code, bank_account_code,
                       revenue_account_code, vat_output_account_code,
                       cogs_account_code, inventory_account_code
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND event_type = 'SALE' AND status = 'APPROVED'
                  AND effective_from <= ?
                  AND (effective_to IS NULL OR effective_to > ?)
                ORDER BY effective_from DESC, approved_at DESC
                LIMIT 1
                """, (rs, i) -> new Mapping(
                rs.getString("policy_version"), rs.getString("cash_account_code"),
                rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                rs.getString("vat_output_account_code"),
                rs.getString("cogs_account_code") == null ? "632" : rs.getString("cogs_account_code"),
                rs.getString("inventory_account_code") == null ? "1561" : rs.getString("inventory_account_code")),
                merchantId, recognitionDate, recognitionDate);
        return rows.isEmpty() ? DEFAULT_MAPPING : rows.get(0);
    }

    /**
     * Retry theo đúng policy_version đã snapshot trên nghĩa vụ, kể cả khi
     * mapping đã RETIRED sau đó. Không tìm thấy phiên bản đã snapshot thì
     * ném lỗi để nghĩa vụ FAILED đối soát, không tự thay mapping khác.
     */
    public Mapping resolveVersion(String merchantId, String policyVersion,
                                  LocalDate recognitionDate) {
        if (policyVersion == null || policyVersion.isBlank()) {
            return resolve(merchantId, recognitionDate);
        }
        var rows = jdbcTemplate.query("""
                SELECT policy_version, cash_account_code, bank_account_code,
                       revenue_account_code, vat_output_account_code,
                       cogs_account_code, inventory_account_code
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND event_type = 'SALE' AND policy_version = ?
                  AND status IN ('APPROVED', 'RETIRED')
                LIMIT 1
                """, (rs, i) -> new Mapping(
                rs.getString("policy_version"), rs.getString("cash_account_code"),
                rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                rs.getString("vat_output_account_code"),
                rs.getString("cogs_account_code") == null ? "632" : rs.getString("cogs_account_code"),
                rs.getString("inventory_account_code") == null ? "1561" : rs.getString("inventory_account_code")), merchantId, policyVersion);
        if (rows.isEmpty()) {
            throw new IllegalStateException(
                    "Không tìm thấy mapping ghi sổ phiên bản " + policyVersion);
        }
        return rows.get(0);
    }
}
