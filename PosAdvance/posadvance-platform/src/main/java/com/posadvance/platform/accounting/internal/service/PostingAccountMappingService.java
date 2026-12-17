package com.posadvance.platform.accounting.internal.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * DEC-ACC-03: quản lý mapping tài khoản ghi sổ theo phiên bản.
 * Merchant luôn lấy từ WorkingContext ở controller; service không nhận
 * tenant từ client. Tạo ở trạng thái DRAFT, duyệt mới chuyển APPROVED
 * kèm người duyệt và thời điểm duyệt; mapping đã duyệt không sửa tại chỗ,
 * muốn đổi phải tạo phiên bản mới.
 */
@Service
@RequiredArgsConstructor
public class PostingAccountMappingService {

    // Mã tài khoản kế toán: bắt đầu bằng chữ số, gồm chữ số/chữ cái/dấu chấm, tối đa 32 ký tự.
    static final Pattern ACCOUNT_CODE = Pattern.compile("^[0-9][0-9A-Za-z.]{0,31}$");
    static final Pattern POLICY_VERSION = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$");

    public record MappingView(UUID id, String eventType, String policyVersion,
                              String cashAccountCode, String bankAccountCode,
                              String revenueAccountCode, String vatOutputAccountCode,
                              String cogsAccountCode, String inventoryAccountCode,
                              String receivableAccountCode, String salesReturnsAccountCode,
                              String refundClearingAccountCode,
                              String status, LocalDate effectiveFrom, LocalDate effectiveTo,
                              String approvedBy, String approvedAt) {
    }

    public record CreateMapping(String policyVersion, String cashAccountCode,
                                String bankAccountCode, String revenueAccountCode,
                                String vatOutputAccountCode, String cogsAccountCode,
                                String inventoryAccountCode, String receivableAccountCode,
                                String salesReturnsAccountCode, String refundClearingAccountCode,
                                LocalDate effectiveFrom, LocalDate effectiveTo) {
        // Tương thích caller cũ chưa khai tài khoản phải thu (null = mặc định giới hạn 131).
        public CreateMapping(String policyVersion, String cashAccountCode, String bankAccountCode,
                             String revenueAccountCode, String vatOutputAccountCode,
                             String cogsAccountCode, String inventoryAccountCode,
                             LocalDate effectiveFrom, LocalDate effectiveTo) {
            this(policyVersion, cashAccountCode, bankAccountCode, revenueAccountCode,
                    vatOutputAccountCode, cogsAccountCode, inventoryAccountCode, null, null, null,
                    effectiveFrom, effectiveTo);
        }
        // Tương thích caller đã khai phải thu nhưng chưa khai returns/clearing (BCR-03).
        public CreateMapping(String policyVersion, String cashAccountCode, String bankAccountCode,
                             String revenueAccountCode, String vatOutputAccountCode,
                             String cogsAccountCode, String inventoryAccountCode,
                             String receivableAccountCode,
                             LocalDate effectiveFrom, LocalDate effectiveTo) {
            this(policyVersion, cashAccountCode, bankAccountCode, revenueAccountCode,
                    vatOutputAccountCode, cogsAccountCode, inventoryAccountCode,
                    receivableAccountCode, null, null, effectiveFrom, effectiveTo);
        }
    }

    private final JdbcTemplate jdbcTemplate;
    private final GroupCapabilityApi groupCapabilityApi;
    private final OrganizationBranchApi organizationBranchApi;

    public List<MappingView> list(String merchantId) {
        return jdbcTemplate.query("""
                SELECT id, event_type, policy_version, cash_account_code, bank_account_code,
                       revenue_account_code, vat_output_account_code, cogs_account_code,
                       inventory_account_code, receivable_account_code, sales_returns_account_code,
                       refund_clearing_account_code, status, effective_from, effective_to,
                       approved_by, approved_at
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND event_type = 'SALE'
                ORDER BY effective_from DESC, created_at DESC
                """, (rs, i) -> new MappingView(
                rs.getObject("id", UUID.class), rs.getString("event_type"),
                rs.getString("policy_version"), rs.getString("cash_account_code"),
                rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                rs.getString("vat_output_account_code"), rs.getString("cogs_account_code"),
                rs.getString("inventory_account_code"), rs.getString("receivable_account_code"), rs.getString("sales_returns_account_code"),
                rs.getString("refund_clearing_account_code"),
                rs.getString("status"),
                rs.getObject("effective_from", LocalDate.class),
                rs.getObject("effective_to", LocalDate.class),
                rs.getString("approved_by"),
                rs.getTimestamp("approved_at") == null ? null
                        : rs.getTimestamp("approved_at").toInstant().toString()),
                merchantId);
    }

    @Transactional
    public MappingView createDraft(String merchantId, String actorMembershipId, CreateMapping request) {
        requireMerchantActor(merchantId, actorMembershipId);
        validate(request);
        validateAccountsExistActivePostable(merchantId, request);
        UUID id = UUID.randomUUID();
        int inserted = jdbcTemplate.update("""
                INSERT INTO accounting_schema.posting_account_mappings
                    (id, merchant_id, event_type, policy_version, cash_account_code,
                     bank_account_code, revenue_account_code, vat_output_account_code,
                     cogs_account_code, inventory_account_code, receivable_account_code,
                     sales_returns_account_code, refund_clearing_account_code, status,
                     effective_from, effective_to)
                VALUES (?, ?, 'SALE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)
                ON CONFLICT (merchant_id, event_type, policy_version) DO NOTHING
                """, id, merchantId, request.policyVersion().trim(),
                request.cashAccountCode().trim(), request.bankAccountCode().trim(),
                request.revenueAccountCode().trim(), request.vatOutputAccountCode().trim(),
                blankToNull(request.cogsAccountCode()), blankToNull(request.inventoryAccountCode()),
                blankToNull(request.receivableAccountCode()),
                blankToNull(request.salesReturnsAccountCode()), blankToNull(request.refundClearingAccountCode()),
                request.effectiveFrom(), request.effectiveTo());
        if (inserted == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Phiên bản mapping đã tồn tại, hãy dùng policyVersion mới");
        }
        return find(merchantId, id);
    }

    /** Duyệt một lần: chỉ DRAFT của đúng Merchant mới chuyển APPROVED. */
    @Transactional
    public MappingView approve(String merchantId, UUID id, String actorMembershipId) {
        requireMerchantActor(merchantId, actorMembershipId);
        requireAccountingCapabilitySelected(merchantId);
        MappingView draft = findForUpdate(merchantId, id);
        if (draft == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mapping");
        }
        if (!"DRAFT".equals(draft.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mapping không còn ở trạng thái DRAFT");
        }
        // Duyệt lại tại thời điểm approve: COA có thể đã đổi sau khi tạo DRAFT.
        validateAccountsExistActivePostable(merchantId, new CreateMapping(draft.policyVersion(),
                draft.cashAccountCode(), draft.bankAccountCode(), draft.revenueAccountCode(),
                draft.vatOutputAccountCode(), draft.cogsAccountCode(), draft.inventoryAccountCode(),
                draft.receivableAccountCode(), draft.salesReturnsAccountCode(), draft.refundClearingAccountCode(),
                draft.effectiveFrom(), draft.effectiveTo()));
        // Khóa advisory theo Merchant+event trong transaction: hai DRAFT khác nhau
        // duyệt song song không thể cùng qua kiểm tra chồng lấn (findForUpdate chỉ
        // khóa từng hàng riêng). Khóa tự giải phóng khi commit/rollback.
        jdbcTemplate.query(
                "SELECT pg_advisory_xact_lock(hashtextextended(? || ':SALE', 0))",
                rs -> null, merchantId);
        requireNoApprovedOverlap(merchantId, draft);
        int updated = jdbcTemplate.update("""
                UPDATE accounting_schema.posting_account_mappings
                SET status = 'APPROVED', approved_by = ?, approved_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND merchant_id = ? AND event_type = 'SALE' AND status = 'DRAFT'
                """, actorMembershipId, id, merchantId);
        if (updated == 0) {
            // Không lộ tồn tại của Merchant khác; đã duyệt/thu hồi cũng trả 409 khi thuộc Merchant này.
            if (findOrNull(merchantId, id) == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mapping");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mapping không còn ở trạng thái DRAFT");
        }
        return find(merchantId, id);
    }


    /**
     * Thu hồi mapping đã duyệt: APPROVED -> RETIRED, giữ nguyên lịch sử và
     * khoảng hiệu lực để nghĩa vụ cũ retry theo policyVersion vẫn truy vết được;
     * ghi sổ mới không chọn bản RETIRED (resolver chỉ lấy APPROVED).
     * Gọi lại khi đã RETIRED trả nguyên trạng (idempotent), DRAFT thì 409.
     */
    @Transactional
    public MappingView retire(String merchantId, UUID id, String actorMembershipId) {
        requireMerchantActor(merchantId, actorMembershipId);
        requireAccountingCapabilitySelected(merchantId);
        MappingView current = findForUpdate(merchantId, id);
        if (current == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mapping");
        }
        if ("RETIRED".equals(current.status())) {
            return current;
        }
        if (!"APPROVED".equals(current.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Chỉ thu hồi được mapping APPROVED");
        }
        jdbcTemplate.update("""
                UPDATE accounting_schema.posting_account_mappings
                SET status = 'RETIRED', updated_at = CURRENT_TIMESTAMP
                WHERE id = ? AND merchant_id = ? AND event_type = 'SALE' AND status = 'APPROVED'
                """, id, merchantId);
        return find(merchantId, id);
    }

    private static void requireMerchantActor(String merchantId, String actorMembershipId) {
        if (merchantId == null || merchantId.isBlank()
                || actorMembershipId == null || actorMembershipId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Thiếu WorkingContext Merchant hoặc danh tính người thực hiện");
        }
    }

    /** ACCOUNTING phải được chọn/hiệu lực cho Merchant; không duyệt mapping ngoài capability. */
    private void requireAccountingCapabilitySelected(String merchantId) {
        boolean ok = organizationBranchApi.findActiveMerchantBranch(merchantId)
                .map(branch -> {
                    var state = groupCapabilityApi.state(branch.groupId(), merchantId, null,
                            GroupCapabilityApi.Capability.ACCOUNTING);
                    return state.effective() || state.selected();
                }).orElse(false);
        if (!ok) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Capability ACCOUNTING chưa được chọn cho Merchant");
        }
    }

    /**
     * Mọi mã phải tồn tại trong COA của đúng Merchant, đang hoạt động, postable
     * VÀ đúng bản chất theo vai trò ghi sổ (category/nature của COA chuẩn TT99):
     * tiền/phải thu/tồn kho là ASSET dư Nợ (phải thu DUAL), doanh thu REVENUE
     * dư Có, VAT đầu ra LIABILITY dư Có, giá vốn EXPENSE dư Nợ. Giảm trừ doanh
     * thu (BCR-03, TT99 không có TK 521) là contra-revenue dư Nợ thuộc
     * REVENUE hoặc EXPENSE; clearing hoàn tiền là ASSET/LIABILITY trung gian.
     * Không kiểm tra bản chất thì mapping duyệt được nhưng ghi sổ sai phía,
     * đối soát thuế/sổ cái lệch không rõ nguyên nhân. Các vai trò cũng không
     * được dùng chung một mã (vd tiền mặt = doanh thu) vì bút toán sẽ tự triệt
     * tiêu và mất dấu vết từng vai trò.
     */
    private void validateAccountsExistActivePostable(String merchantId, CreateMapping r) {
        requirePostable(merchantId, "cashAccountCode", r.cashAccountCode(),
                java.util.Set.of("ASSET"), java.util.Set.of("DEBIT", "DUAL"));
        requirePostable(merchantId, "bankAccountCode", r.bankAccountCode(),
                java.util.Set.of("ASSET"), java.util.Set.of("DEBIT", "DUAL"));
        requirePostable(merchantId, "revenueAccountCode", r.revenueAccountCode(),
                java.util.Set.of("REVENUE"), java.util.Set.of("CREDIT", "DUAL"));
        requirePostable(merchantId, "vatOutputAccountCode", r.vatOutputAccountCode(),
                java.util.Set.of("LIABILITY"), java.util.Set.of("CREDIT", "DUAL"));
        // Phải thu khai tường minh phải là tài khoản COA thật của Merchant như mọi mã khác;
        // bỏ trống giữ mặc định giới hạn 131 ở resolver, không tự suy diễn khi duyệt.
        if (r.receivableAccountCode() != null && !r.receivableAccountCode().isBlank()) {
            requirePostable(merchantId, "receivableAccountCode", r.receivableAccountCode(),
                    java.util.Set.of("ASSET"), java.util.Set.of("DEBIT", "DUAL"));
        }
        // BCR-03: khai returns/clearing phải là COA thật; bỏ trống = chưa cấu hình,
        // ghi sổ trả hàng sẽ FAILED rõ lý do, không đoán 521/clearing.
        if (r.salesReturnsAccountCode() != null && !r.salesReturnsAccountCode().isBlank()) {
            requirePostable(merchantId, "salesReturnsAccountCode", r.salesReturnsAccountCode(),
                    java.util.Set.of("REVENUE", "EXPENSE"), java.util.Set.of("DEBIT", "DUAL"));
            requirePostable(merchantId, "refundClearingAccountCode", r.refundClearingAccountCode(),
                    java.util.Set.of("ASSET", "LIABILITY"),
                    java.util.Set.of("DEBIT", "CREDIT", "DUAL"));
        }
        if (r.cogsAccountCode() != null && !r.cogsAccountCode().isBlank()) {
            requirePostable(merchantId, "cogsAccountCode", r.cogsAccountCode(),
                    java.util.Set.of("EXPENSE"), java.util.Set.of("DEBIT", "DUAL"));
            requirePostable(merchantId, "inventoryAccountCode", r.inventoryAccountCode(),
                    java.util.Set.of("ASSET"), java.util.Set.of("DEBIT", "DUAL"));
        }
    }

    /** Một mã tài khoản không được gánh hai vai trò ghi sổ khác nhau trong cùng mapping. */
    private static void requireDistinctRoleCodes(CreateMapping r) {
        var seen = new java.util.HashMap<String, String>();
        var roles = new java.util.LinkedHashMap<String, String>();
        roles.put("cashAccountCode", r.cashAccountCode());
        roles.put("bankAccountCode", r.bankAccountCode());
        roles.put("revenueAccountCode", r.revenueAccountCode());
        roles.put("vatOutputAccountCode", r.vatOutputAccountCode());
        roles.put("receivableAccountCode", r.receivableAccountCode());
        roles.put("salesReturnsAccountCode", r.salesReturnsAccountCode());
        roles.put("refundClearingAccountCode", r.refundClearingAccountCode());
        roles.put("cogsAccountCode", r.cogsAccountCode());
        roles.put("inventoryAccountCode", r.inventoryAccountCode());
        roles.forEach((field, code) -> {
            if (code == null || code.isBlank()) return;
            String previous = seen.putIfAbsent(code.trim(), field);
            if (previous != null) {
                throw bad(field + " trùng mã với " + previous + ": " + code.trim()
                        + " — mỗi vai trò ghi sổ phải dùng tài khoản riêng");
            }
        });
    }

    private void requirePostable(String merchantId, String field, String code,
                                 java.util.Set<String> categories,
                                 java.util.Set<String> natures) {
        var rows = jdbcTemplate.query("""
                SELECT a.category, a.nature FROM accounting_schema.accounts a
                JOIN accounting_schema.chart_of_accounts c ON c.id = a.chart_of_accounts_id
                WHERE a.merchant_id = ? AND a.code = ?
                  AND a.is_active = TRUE AND a.is_postable = TRUE
                  AND c.is_active = TRUE AND (c.merchant_id = ? OR c.merchant_id IS NULL)
                """, (rs, rowNum) -> new String[]{rs.getString("category"), rs.getString("nature")},
                merchantId, code.trim(), merchantId);
        if (rows.isEmpty()) {
            throw bad(field + " không tồn tại trong COA của Merchant, đã ngưng hoạt động hoặc không được phép ghi sổ: " + code.trim());
        }
        boolean natureOk = rows.stream().anyMatch(row ->
                categories.contains(row[0]) && natures.contains(row[1]));
        if (!natureOk) {
            throw bad(field + " sai bản chất tài khoản cho vai trò ghi sổ (cần category "
                    + categories + ", nature " + natures + "): " + code.trim());
        }
    }

    /** Khoảng nửa mở [from,to) của bản APPROVED không được chồng lấn bản APPROVED khác. */
    private void requireNoApprovedOverlap(String merchantId, MappingView draft) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND event_type = 'SALE' AND status = 'APPROVED' AND id <> ?
                  AND effective_from < COALESCE(?::date, DATE 'infinity')
                  AND COALESCE(effective_to, DATE 'infinity') > ?::date
                """, Integer.class, merchantId, draft.id(), draft.effectiveTo(), draft.effectiveFrom());
        if (count != null && count > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Khoảng hiệu lực chồng lấn mapping APPROVED hiện có");
        }
    }

    private MappingView findForUpdate(String merchantId, UUID id) {
        var rows = jdbcTemplate.query("""
                SELECT id, event_type, policy_version, cash_account_code, bank_account_code,
                       revenue_account_code, vat_output_account_code, cogs_account_code,
                       inventory_account_code, receivable_account_code, sales_returns_account_code,
                       refund_clearing_account_code, status, effective_from, effective_to,
                       approved_by, approved_at
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND id = ? FOR UPDATE
                """, (rs, i) -> new MappingView(
                rs.getObject("id", UUID.class), rs.getString("event_type"),
                rs.getString("policy_version"), rs.getString("cash_account_code"),
                rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                rs.getString("vat_output_account_code"), rs.getString("cogs_account_code"),
                rs.getString("inventory_account_code"), rs.getString("receivable_account_code"), rs.getString("sales_returns_account_code"),
                rs.getString("refund_clearing_account_code"),
                rs.getString("status"),
                rs.getObject("effective_from", LocalDate.class),
                rs.getObject("effective_to", LocalDate.class),
                rs.getString("approved_by"),
                rs.getTimestamp("approved_at") == null ? null
                        : rs.getTimestamp("approved_at").toInstant().toString()),
                merchantId, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    static void validate(CreateMapping r) {
        if (r == null || r.policyVersion() == null
                || !POLICY_VERSION.matcher(r.policyVersion().trim()).matches()) {
            throw bad("policyVersion không hợp lệ");
        }
        requireCode("cashAccountCode", r.cashAccountCode());
        requireCode("bankAccountCode", r.bankAccountCode());
        requireCode("revenueAccountCode", r.revenueAccountCode());
        requireCode("vatOutputAccountCode", r.vatOutputAccountCode());
        optionalCode("cogsAccountCode", r.cogsAccountCode());
        optionalCode("inventoryAccountCode", r.inventoryAccountCode());
        optionalCode("receivableAccountCode", r.receivableAccountCode());
        optionalCode("salesReturnsAccountCode", r.salesReturnsAccountCode());
        optionalCode("refundClearingAccountCode", r.refundClearingAccountCode());
        if ((r.salesReturnsAccountCode() == null || r.salesReturnsAccountCode().isBlank())
                != (r.refundClearingAccountCode() == null || r.refundClearingAccountCode().isBlank())) {
            throw bad("salesReturnsAccountCode và refundClearingAccountCode phải khai báo cùng nhau (BCR-03)");
        }
        if ((r.cogsAccountCode() == null || r.cogsAccountCode().isBlank())
                != (r.inventoryAccountCode() == null || r.inventoryAccountCode().isBlank())) {
            throw bad("cogsAccountCode và inventoryAccountCode phải khai báo cùng nhau");
        }
        if (r.effectiveFrom() == null) {
            throw bad("effectiveFrom là bắt buộc");
        }
        if (r.effectiveTo() != null && !r.effectiveTo().isAfter(r.effectiveFrom())) {
            throw bad("effectiveTo phải sau effectiveFrom (khoảng nửa mở)");
        }
        requireDistinctRoleCodes(r);
    }

    private static void requireCode(String field, String value) {
        if (value == null || !ACCOUNT_CODE.matcher(value.trim()).matches()) {
            throw bad(field + " không đúng định dạng mã tài khoản");
        }
    }

    private static void optionalCode(String field, String value) {
        if (value != null && !value.isBlank()) {
            requireCode(field, value);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private MappingView find(String merchantId, UUID id) {
        MappingView view = findOrNull(merchantId, id);
        if (view == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mapping");
        }
        return view;
    }

    private MappingView findOrNull(String merchantId, UUID id) {
        var rows = jdbcTemplate.query("""
                SELECT id, event_type, policy_version, cash_account_code, bank_account_code,
                       revenue_account_code, vat_output_account_code, cogs_account_code,
                       inventory_account_code, receivable_account_code, sales_returns_account_code,
                       refund_clearing_account_code, status, effective_from, effective_to,
                       approved_by, approved_at
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND id = ?
                """, (rs, i) -> new MappingView(
                rs.getObject("id", UUID.class), rs.getString("event_type"),
                rs.getString("policy_version"), rs.getString("cash_account_code"),
                rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                rs.getString("vat_output_account_code"), rs.getString("cogs_account_code"),
                rs.getString("inventory_account_code"), rs.getString("receivable_account_code"), rs.getString("sales_returns_account_code"),
                rs.getString("refund_clearing_account_code"),
                rs.getString("status"),
                rs.getObject("effective_from", LocalDate.class),
                rs.getObject("effective_to", LocalDate.class),
                rs.getString("approved_by"),
                rs.getTimestamp("approved_at") == null ? null
                        : rs.getTimestamp("approved_at").toInstant().toString()),
                merchantId, id);
        return rows.isEmpty() ? null : rows.get(0);
    }
}
