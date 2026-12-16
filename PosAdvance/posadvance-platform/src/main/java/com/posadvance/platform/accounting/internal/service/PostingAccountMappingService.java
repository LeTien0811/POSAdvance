package com.posadvance.platform.accounting.internal.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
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
                              String status, LocalDate effectiveFrom, LocalDate effectiveTo,
                              String approvedBy, String approvedAt) {
    }

    public record CreateMapping(String policyVersion, String cashAccountCode,
                                String bankAccountCode, String revenueAccountCode,
                                String vatOutputAccountCode, String cogsAccountCode,
                                String inventoryAccountCode, LocalDate effectiveFrom,
                                LocalDate effectiveTo) {
    }

    private final JdbcTemplate jdbcTemplate;

    public List<MappingView> list(String merchantId) {
        return jdbcTemplate.query("""
                SELECT id, event_type, policy_version, cash_account_code, bank_account_code,
                       revenue_account_code, vat_output_account_code, cogs_account_code,
                       inventory_account_code, status, effective_from, effective_to,
                       approved_by, approved_at
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND event_type = 'SALE'
                ORDER BY effective_from DESC, created_at DESC
                """, (rs, i) -> new MappingView(
                rs.getObject("id", UUID.class), rs.getString("event_type"),
                rs.getString("policy_version"), rs.getString("cash_account_code"),
                rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                rs.getString("vat_output_account_code"), rs.getString("cogs_account_code"),
                rs.getString("inventory_account_code"), rs.getString("status"),
                rs.getObject("effective_from", LocalDate.class),
                rs.getObject("effective_to", LocalDate.class),
                rs.getString("approved_by"),
                rs.getTimestamp("approved_at") == null ? null
                        : rs.getTimestamp("approved_at").toInstant().toString()),
                merchantId);
    }

    @Transactional
    public MappingView createDraft(String merchantId, CreateMapping request) {
        validate(request);
        UUID id = UUID.randomUUID();
        int inserted = jdbcTemplate.update("""
                INSERT INTO accounting_schema.posting_account_mappings
                    (id, merchant_id, event_type, policy_version, cash_account_code,
                     bank_account_code, revenue_account_code, vat_output_account_code,
                     cogs_account_code, inventory_account_code, status,
                     effective_from, effective_to)
                VALUES (?, ?, 'SALE', ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?)
                ON CONFLICT (merchant_id, event_type, policy_version) DO NOTHING
                """, id, merchantId, request.policyVersion().trim(),
                request.cashAccountCode().trim(), request.bankAccountCode().trim(),
                request.revenueAccountCode().trim(), request.vatOutputAccountCode().trim(),
                blankToNull(request.cogsAccountCode()), blankToNull(request.inventoryAccountCode()),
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
        if (actorMembershipId == null || actorMembershipId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Thiếu danh tính người duyệt");
        }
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
                       inventory_account_code, status, effective_from, effective_to,
                       approved_by, approved_at
                FROM accounting_schema.posting_account_mappings
                WHERE merchant_id = ? AND id = ?
                """, (rs, i) -> new MappingView(
                rs.getObject("id", UUID.class), rs.getString("event_type"),
                rs.getString("policy_version"), rs.getString("cash_account_code"),
                rs.getString("bank_account_code"), rs.getString("revenue_account_code"),
                rs.getString("vat_output_account_code"), rs.getString("cogs_account_code"),
                rs.getString("inventory_account_code"), rs.getString("status"),
                rs.getObject("effective_from", LocalDate.class),
                rs.getObject("effective_to", LocalDate.class),
                rs.getString("approved_by"),
                rs.getTimestamp("approved_at") == null ? null
                        : rs.getTimestamp("approved_at").toInstant().toString()),
                merchantId, id);
        return rows.isEmpty() ? null : rows.get(0);
    }
}
