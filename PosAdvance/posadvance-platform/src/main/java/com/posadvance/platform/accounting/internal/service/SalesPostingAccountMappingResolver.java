package com.posadvance.platform.accounting.internal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeSet;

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
                          String inventoryAccount, String receivableAccount,
                          String salesReturnsAccount, String refundClearingAccount) {
        // Tương thích constructor cũ (test/caller chưa khai returns/clearing).
        public Mapping(String policyVersion, String cashAccount, String bankAccount,
                       String revenueAccount, String vatOutputAccount, String cogsAccount,
                       String inventoryAccount, String receivableAccount) {
            this(policyVersion, cashAccount, bankAccount, revenueAccount, vatOutputAccount,
                    cogsAccount, inventoryAccount, receivableAccount, null, null);
        }
        public String settlementAccount(boolean cashPayment) {
            return cashPayment ? cashAccount : bankAccount;
        }
    }

    static final Mapping DEFAULT_MAPPING =
            new Mapping(null, "1111", "1121", "5111", "33311", "632", "1561", "131", null, null);

    private final JdbcTemplate jdbcTemplate;

    /** Mapping hiệu lực tại ngày ghi nhận; mới nhất theo effective_from. */
    public Mapping resolve(String merchantId, LocalDate recognitionDate) {
        var rows = jdbcTemplate.query("""
                SELECT policy_version, cash_account_code, bank_account_code,
                       revenue_account_code, vat_output_account_code,
                       cogs_account_code, inventory_account_code, receivable_account_code,
                       sales_returns_account_code, refund_clearing_account_code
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
                rs.getString("inventory_account_code") == null ? "1561" : rs.getString("inventory_account_code"),
                rs.getString("receivable_account_code") == null ? "131" : rs.getString("receivable_account_code"),
                rs.getString("sales_returns_account_code"), rs.getString("refund_clearing_account_code")),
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
                       cogs_account_code, inventory_account_code, receivable_account_code,
                       sales_returns_account_code, refund_clearing_account_code
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND event_type = 'SALE' AND policy_version = ?
                  AND status IN ('APPROVED', 'RETIRED')
                LIMIT 1
                """, (rs, i) -> new Mapping(
                rs.getString("policy_version"), rs.getString("cash_account_code"),
                rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                rs.getString("vat_output_account_code"),
                rs.getString("cogs_account_code") == null ? "632" : rs.getString("cogs_account_code"),
                rs.getString("inventory_account_code") == null ? "1561" : rs.getString("inventory_account_code"),
                rs.getString("receivable_account_code") == null ? "131" : rs.getString("receivable_account_code"),
                rs.getString("sales_returns_account_code"), rs.getString("refund_clearing_account_code")), merchantId, policyVersion);
        if (rows.isEmpty()) {
            throw new IllegalStateException(
                    "Không tìm thấy mapping ghi sổ phiên bản " + policyVersion);
        }
        return rows.get(0);
    }

    /** Một mapping kèm khoảng hiệu lực nửa mở [effectiveFrom, effectiveTo). */
    public record EffectiveMapping(Mapping mapping, LocalDate effectiveFrom,
                                   LocalDate effectiveTo,
                                   java.time.OffsetDateTime approvedAt) {
        boolean covers(LocalDate date) {
            return !date.isBefore(effectiveFrom)
                    && (effectiveTo == null || date.isBefore(effectiveTo));
        }
    }

    /**
     * Mọi mapping SALE đã từng APPROVED (APPROVED hoặc RETIRED sau khi đã
     * duyệt) chồng lấn khoảng nửa mở [from, toExclusive):
     * effective_from < toExclusive AND (effective_to IS NULL OR
     * effective_to > from). DRAFT không bao giờ tính. RETIRED vẫn tính vì
     * bút toán lịch sử trong kỳ có thể đã ghi theo mapping đó trước khi
     * thu hồi; resolve() cho ghi sổ mới vẫn chỉ dùng APPROVED.
     */
    public List<EffectiveMapping> listOverlapping(String merchantId,
                                                  LocalDate from, LocalDate toExclusive) {
        return jdbcTemplate.query("""
                SELECT policy_version, cash_account_code, bank_account_code,
                       revenue_account_code, vat_output_account_code,
                       cogs_account_code, inventory_account_code, receivable_account_code,
                       sales_returns_account_code, refund_clearing_account_code,
                       effective_from, effective_to, approved_at
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND event_type = 'SALE'
                  AND status IN ('APPROVED', 'RETIRED')
                  AND effective_from < ?
                  AND (effective_to IS NULL OR effective_to > ?)
                ORDER BY effective_from, approved_at
                """, (rs, i) -> new EffectiveMapping(
                new Mapping(
                        rs.getString("policy_version"), rs.getString("cash_account_code"),
                        rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                        rs.getString("vat_output_account_code"),
                        rs.getString("cogs_account_code") == null ? "632" : rs.getString("cogs_account_code"),
                        rs.getString("inventory_account_code") == null ? "1561" : rs.getString("inventory_account_code"),
                rs.getString("receivable_account_code") == null ? "131" : rs.getString("receivable_account_code"),
                rs.getString("sales_returns_account_code"), rs.getString("refund_clearing_account_code")),
                rs.getObject("effective_from", LocalDate.class),
                rs.getObject("effective_to", LocalDate.class),
                rs.getObject("approved_at", java.time.OffsetDateTime.class)),
                merchantId, toExclusive, from);
    }

    /**
     * Mapping thắng tại từng đoạn của [from, toExclusive), theo thứ tự
     * thời gian. Chia khoảng tại mọi mốc effective_from/effective_to nằm
     * trong khoảng (không chỉ tra đầu/cuối kỳ nên không sót mapping chỉ
     * hiệu lực ở giữa kỳ), tại mỗi mốc chọn mapping bao phủ mốc đó với
     * effective_from mới nhất, hòa thì approved_at mới nhất — cùng thứ tự
     * resolve() khi ghi sổ. Đoạn không mapping nào bao phủ dùng
     * DEFAULT_MAPPING. Phân biệt theo (vatOutputAccount, policyVersion).
     */
    public List<Mapping> mappingsEffectiveWithin(String merchantId,
                                                 LocalDate from, LocalDate toExclusive) {
        if (from == null || toExclusive == null || !toExclusive.isAfter(from)) {
            return List.of();
        }
        return mappingsEffectiveWithin(
                listOverlapping(merchantId, from, toExclusive), from, toExclusive);
    }

    /** Logic chọn mapping thắng từng đoạn; thuần, kiểm thử không cần DB. */
    static List<Mapping> mappingsEffectiveWithin(List<EffectiveMapping> overlapping,
                                                 LocalDate from, LocalDate toExclusive) {
        TreeSet<LocalDate> breakpoints = new TreeSet<>();
        breakpoints.add(from);
        for (EffectiveMapping e : overlapping) {
            if (e.effectiveFrom().isAfter(from) && e.effectiveFrom().isBefore(toExclusive)) {
                breakpoints.add(e.effectiveFrom());
            }
            if (e.effectiveTo() != null
                    && e.effectiveTo().isAfter(from) && e.effectiveTo().isBefore(toExclusive)) {
                breakpoints.add(e.effectiveTo());
            }
        }
        var winners = new LinkedHashMap<String, Mapping>();
        for (LocalDate segmentStart : breakpoints) {
            Mapping winner = overlapping.stream()
                    .filter(e -> e.covers(segmentStart))
                    .max(java.util.Comparator
                            .comparing(EffectiveMapping::effectiveFrom)
                            .thenComparing(EffectiveMapping::approvedAt,
                                    java.util.Comparator.nullsFirst(
                                            java.util.Comparator.naturalOrder())))
                    .map(EffectiveMapping::mapping)
                    .orElse(DEFAULT_MAPPING);
            winners.putIfAbsent(
                    winner.vatOutputAccount() + "\0" + winner.policyVersion(), winner);
        }
        return new ArrayList<>(winners.values());
    }
}
