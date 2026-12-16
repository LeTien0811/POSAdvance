package com.posadvance.platform.finance.internal.debt;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import com.posadvance.platform.customer.api.CustomerApi;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** FIN-07 sổ nợ khách: ghi nợ/trả nợ từng phần, idempotent, không trả vượt số dư. */
@Service
public class CustomerDebtService {
    private final JdbcTemplate jdbc;
    private final CustomerApi customers;
    public CustomerDebtService(JdbcTemplate jdbc, CustomerApi customers) {
        this.jdbc = jdbc; this.customers = customers;
    }

    public record Entry(UUID id, UUID customerId, UUID orderId, String entryType, BigDecimal amount,
                        String currency, String note, String createdAt) { }
    public record Balance(UUID customerId, BigDecimal balance, long entryCount) { }
    public record RecordResult(UUID entryId, BigDecimal balance, boolean duplicate) { }

    @Transactional
    public RecordResult record(UUID merchantId, UUID actorMembershipId, UUID customerId, UUID orderId,
                               String entryType, BigDecimal amount, String idempotencyKey, String note) {
        if (merchantId == null || customerId == null) throw new IllegalArgumentException("Thiếu Merchant/khách hàng");
        // Không tin customerId client gửi: khách phải thuộc Merchant của WorkingContext.
        if (!customers.existsForMerchant(merchantId.toString(), customerId))
            throw new IllegalArgumentException("Khách hàng không thuộc Merchant hiện tại");
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Số tiền phải > 0");
        if (!"CHARGE".equals(entryType) && !"REPAYMENT".equals(entryType))
            throw new IllegalArgumentException("Loại bút toán nợ không hợp lệ");
        if (idempotencyKey == null || idempotencyKey.isBlank())
            throw new IllegalArgumentException("Thiếu idempotencyKey");
        // Khóa theo Merchant+khách để kiểm tra số dư và ghi nguyên tử.
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?::text, 0))",
                Object.class, merchantId + ":" + customerId);
        var existing = jdbc.query("SELECT id FROM finance_schema.customer_debt_entries WHERE merchant_id=? AND idempotency_key=?",
                (rs, i) -> rs.getObject(1, UUID.class), merchantId, idempotencyKey);
        if (!existing.isEmpty()) return new RecordResult(existing.get(0), balance(merchantId, customerId), true);
        BigDecimal current = balance(merchantId, customerId);
        if ("REPAYMENT".equals(entryType) && amount.compareTo(current) > 0)
            throw new IllegalArgumentException("Số tiền trả vượt số dư nợ hiện tại");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO finance_schema.customer_debt_entries(id,merchant_id,customer_id,order_id,entry_type,amount,idempotency_key,actor_membership_id,note) VALUES (?,?,?,?,?,?,?,?,?)",
                id, merchantId, customerId, orderId, entryType, amount, idempotencyKey, actorMembershipId, note);
        return new RecordResult(id, balance(merchantId, customerId), false);
    }

    public BigDecimal balance(UUID merchantId, UUID customerId) {
        BigDecimal v = jdbc.queryForObject(
            "SELECT COALESCE(SUM(CASE WHEN entry_type='CHARGE' THEN amount ELSE -amount END),0) FROM finance_schema.customer_debt_entries WHERE merchant_id=? AND customer_id=?",
            BigDecimal.class, merchantId, customerId);
        return v == null ? BigDecimal.ZERO : v;
    }

    public List<Balance> balances(UUID merchantId) {
        return jdbc.query(
            "SELECT customer_id, SUM(CASE WHEN entry_type='CHARGE' THEN amount ELSE -amount END), COUNT(*) FROM finance_schema.customer_debt_entries WHERE merchant_id=? GROUP BY customer_id HAVING SUM(CASE WHEN entry_type='CHARGE' THEN amount ELSE -amount END) <> 0 ORDER BY 2 DESC",
            (rs, i) -> new Balance(rs.getObject(1, UUID.class), rs.getBigDecimal(2), rs.getLong(3)), merchantId);
    }

    public List<Entry> entries(UUID merchantId, UUID customerId) {
        return jdbc.query(
            "SELECT id,customer_id,order_id,entry_type,amount,currency,note,created_at::text FROM finance_schema.customer_debt_entries WHERE merchant_id=? AND customer_id=? ORDER BY created_at DESC LIMIT 200",
            (rs, i) -> new Entry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class), rs.getString(4), rs.getBigDecimal(5),
                    rs.getString(6), rs.getString(7), rs.getString(8)), merchantId, customerId);
    }
}
