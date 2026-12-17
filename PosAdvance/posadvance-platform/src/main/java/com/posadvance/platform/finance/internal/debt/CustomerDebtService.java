package com.posadvance.platform.finance.internal.debt;

import com.posadvance.platform.finance.api.CustomerDebtApi;
import com.posadvance.platform.accounting.api.SalesPostingApi;
import com.posadvance.platform.customer.api.CustomerApi;
import com.posadvance.platform.finance.api.MoneyMovementApi;
import com.posadvance.platform.order.api.DebtOrderCloseApi;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FIN-07 sổ nợ khách + BCR-02: trả nợ PHÂN BỔ THỦ CÔNG theo từng khoản nợ
 * gốc (CHARGE entry) do người dùng chọn tường minh. Không FIFO/mặc định,
 * không tự chuyển phần thừa, không advance. Tổng phân bổ phải bằng đúng số
 * tiền thu thật vào MoneyAccount, nguyên tử trong cùng transaction.
 */
@Service
public class CustomerDebtService implements CustomerDebtApi {
    private final JdbcTemplate jdbc;
    private final MoneyMovementApi moneyMovements;
    private final CustomerApi customers;
    public CustomerDebtService(JdbcTemplate jdbc, MoneyMovementApi moneyMovements, CustomerApi customers) {
        this.jdbc = jdbc; this.moneyMovements = moneyMovements; this.customers = customers;
    }
    // Optional để không phá fixture dựng tay; có bean thì bắt buộc dùng.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DebtOrderCloseApi debtOrderClose;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SalesPostingApi salesPosting;

    public record Entry(UUID id, UUID customerId, UUID orderId, String entryType, BigDecimal amount,
                        String currency, String note, String createdAt) { }
    public record Balance(UUID customerId, BigDecimal balance, long entryCount,
                          BigDecimal legacyUnallocatedAmount) {
        public Balance(UUID customerId, BigDecimal balance, long entryCount) {
            this(customerId, balance, entryCount, BigDecimal.ZERO);
        }
    }
    /** Entry giảm nợ lịch sử chưa phân bổ (trước BCR-02): cần đối soát thủ công. */
    public record LegacyUnallocatedEntry(UUID entryId, String entryType, BigDecimal amount,
                                         BigDecimal allocatedAmount, BigDecimal unallocatedAmount,
                                         String currency, String createdAt) { }
    public record RecordResult(UUID entryId, BigDecimal balance, boolean duplicate,
                               List<UUID> closedOrderIds) {
        public RecordResult(UUID entryId, BigDecimal balance, boolean duplicate) {
            this(entryId, balance, duplicate, List.of());
        }
    }
    /** Khoản nợ còn mở để người dùng chọn phân bổ: gốc / đã phân bổ / còn lại. */
    public record OpenObligation(UUID chargeEntryId, UUID orderId, BigDecimal originalAmount,
                                 BigDecimal allocatedAmount, BigDecimal remainingAmount,
                                 String currency, String note, String createdAt) { }
    private record ChargeRow(UUID id, UUID orderId, BigDecimal amount, String currency,
                             BigDecimal allocated) {
        BigDecimal remaining() { return amount.subtract(allocated); }
    }

    /** Kiểm tra thuần payload phân bổ (không DB): bắt buộc, không trùng, tổng khớp. */
    static void validateAllocations(BigDecimal amount, List<Allocation> allocations) {
        if (allocations == null || allocations.isEmpty())
            throw new IllegalArgumentException(
                    "BCR-02: phải chọn thủ công khoản nợ và số tiền phân bổ cho từng khoản");
        var seen = new HashSet<UUID>();
        BigDecimal total = BigDecimal.ZERO;
        for (Allocation a : allocations) {
            if (a == null || a.chargeEntryId() == null)
                throw new IllegalArgumentException("BCR-02: thiếu khoản nợ được chọn");
            if (a.amount() == null || a.amount().signum() <= 0)
                throw new IllegalArgumentException("BCR-02: số tiền phân bổ phải > 0");
            if (!seen.add(a.chargeEntryId()))
                throw new IllegalArgumentException("BCR-02: khoản nợ bị chọn trùng");
            total = total.add(a.amount());
        }
        if (total.compareTo(amount) != 0)
            throw new IllegalArgumentException(
                    "BCR-02: tổng phân bổ phải bằng đúng số tiền thu, không thừa/thiếu");
    }

    @Transactional
    public RecordResult record(UUID merchantId, UUID actorMembershipId, UUID customerId, UUID orderId,
                               String entryType, BigDecimal amount, String idempotencyKey, String note) {
        if (!"CHARGE".equals(entryType))
            throw new IllegalArgumentException(
                    "BCR-02: trả nợ phải phân bổ thủ công theo khoản nợ, không ghi REPAYMENT trực tiếp");
        if (merchantId == null || customerId == null) throw new IllegalArgumentException("Thiếu Merchant/khách hàng");
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Số tiền phải > 0");
        if (idempotencyKey == null || idempotencyKey.isBlank())
            throw new IllegalArgumentException("Thiếu idempotencyKey");
        requireCustomerOfMerchant(merchantId, customerId);
        lockCustomer(merchantId, customerId);
        var existing = findByKey(merchantId, idempotencyKey);
        if (existing != null) {
            // Idempotency gắn payload: cùng key khác nội dung là lỗi, không trả kết quả cũ.
            if (!"CHARGE".equals(existing.entryType()) || !customerId.equals(existing.customerId())
                    || amount.compareTo(existing.amount()) != 0
                    || (orderId == null ? existing.orderId() != null
                                        : !orderId.equals(existing.orderId())))
                throw new IllegalStateException("DEBT_IDEMPOTENCY_PAYLOAD_MISMATCH");
            return new RecordResult(existing.id(), balance(merchantId, customerId), true);
        }
        UUID id = insertEntry(merchantId, actorMembershipId, customerId, orderId,
                "CHARGE", amount, idempotencyKey, note, null);
        return new RecordResult(id, balance(merchantId, customerId), false);
    }

    @Override
    @Transactional
    public DebtResult chargeForOrder(UUID merchantId, UUID customerId, UUID orderId, BigDecimal amount, String note) {
        if (orderId == null) throw new IllegalArgumentException("Thiếu đơn hàng ghi nợ");
        var r = record(merchantId, null, customerId, orderId, "CHARGE", amount,
                "ORDER_DEBT:" + orderId, note);
        return new DebtResult(r.entryId(), r.balance(), r.duplicate());
    }

    @Override
    @Transactional
    public DebtResult repay(UUID merchantId, UUID actorMembershipId, UUID customerId, UUID moneyAccountId,
                            BigDecimal amount, String idempotencyKey, String note,
                            List<Allocation> allocations) {
        if (merchantId == null || customerId == null) throw new IllegalArgumentException("Thiếu Merchant/khách hàng");
        if (moneyAccountId == null) throw new IllegalArgumentException("Thiếu tài khoản tiền nhận trả nợ");
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Số tiền phải > 0");
        if (idempotencyKey == null || idempotencyKey.isBlank())
            throw new IllegalArgumentException("Thiếu idempotencyKey");
        validateAllocations(amount, allocations);
        requireCustomerOfMerchant(merchantId, customerId);
        // Khóa khách + khóa từng CHARGE row (thứ tự id cố định tránh deadlock)
        // TRƯỚC khi thu tiền: allocation không hợp lệ thì không chạm MoneyAccount.
        lockCustomer(merchantId, customerId);
        var existing = findByKey(merchantId, idempotencyKey);
        if (existing != null) {
            if (!"REPAYMENT".equals(existing.entryType()) || !customerId.equals(existing.customerId())
                    || amount.compareTo(existing.amount()) != 0
                    || (existing.moneyAccountId() != null
                        && !moneyAccountId.equals(existing.moneyAccountId()))
                    || !sameAllocations(allocationsOf(existing.id()), allocations))
                throw new IllegalStateException("DEBT_IDEMPOTENCY_PAYLOAD_MISMATCH");
            return new DebtResult(existing.id(), balance(merchantId, customerId), true,
                    List.of(), allocations);
        }
        requireNoLegacyUnallocated(merchantId, customerId);
        Map<UUID, ChargeRow> charges = lockCharges(merchantId, customerId, allocations);
        for (Allocation a : allocations) {
            ChargeRow charge = charges.get(a.chargeEntryId());
            // Truy vấn đã scope Merchant+khách+CHARGE: khoản của khách/Merchant
            // khác, không tồn tại hoặc không phải nợ gốc đều bị từ chối như nhau.
            if (charge == null)
                throw new IllegalArgumentException(
                        "BCR-02: khoản nợ không thuộc khách hàng này hoặc không còn mở");
            if (!"VND".equals(charge.currency()))
                throw new IllegalArgumentException("BCR-02: tiền tệ khoản nợ không hợp lệ");
            if (charge.remaining().signum() <= 0)
                throw new IllegalArgumentException("BCR-02: khoản nợ đã đóng");
            if (a.amount().compareTo(charge.remaining()) > 0)
                throw new IllegalArgumentException(
                        "BCR-02: phân bổ vượt số còn lại của khoản nợ đã chọn");
        }
        // Tiền vào tài khoản thật; Casso chờ đối soát thì chưa giảm nợ.
        var movement = moneyMovements.confirm(merchantId.toString(),
                actorMembershipId == null ? null : actorMembershipId.toString(),
                new MoneyMovementApi.ConfirmCommand(moneyAccountId, MoneyMovementApi.Direction.IN,
                        amount, "VND", MoneyMovementApi.SourceType.MANUAL,
                        "DEBT_REPAY:" + idempotencyKey, customerId.toString(), null,
                        note == null ? "Khách trả nợ" : note));
        if (!"CONFIRMED".equals(movement.status()))
            throw new IllegalStateException("DEBT_REPAYMENT_MONEY_NOT_CONFIRMED:" + movement.status());
        UUID repaymentId = insertEntry(merchantId, actorMembershipId, customerId, null,
                "REPAYMENT", amount, idempotencyKey, note, moneyAccountId);
        for (Allocation a : allocations) {
            jdbc.update("INSERT INTO finance_schema.customer_debt_allocations"
                            + "(id,merchant_id,customer_id,repayment_entry_id,charge_entry_id,amount,currency) "
                            + "VALUES (?,?,?,?,?,?,?)",
                    UUID.randomUUID(), merchantId, customerId, repaymentId,
                    a.chargeEntryId(), a.amount(), "VND");
        }
        // Ghi sổ theo TỪNG allocation để truy vết khoản nợ gốc và giữ nguyên
        // tài khoản phải thu/policy gốc của đơn bán ghi nợ (BCR-02/DEC-ACC-03).
        // Không ghi lại doanh thu/VAT khi thu nợ.
        if (salesPosting != null) {
            String accountType = jdbc.query(
                    "SELECT account_type FROM finance_schema.money_accounts WHERE id=? AND merchant_id=?",
                    (rs, i) -> rs.getString(1), moneyAccountId, merchantId.toString())
                    .stream().findFirst().orElse(null);
            var recognition = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
            for (Allocation a : allocations) {
                salesPosting.postDebtRepaymentForObligation(merchantId.toString(),
                        customerId.toString(),
                        charges.get(a.chargeEntryId()).orderId() == null ? null
                                : charges.get(a.chargeEntryId()).orderId().toString(),
                        a.chargeEntryId().toString(), a.amount(), "CASH".equals(accountType),
                        actorMembershipId == null ? null : actorMembershipId.toString(),
                        recognition, idempotencyKey + ":" + a.chargeEntryId());
            }
        }
        // Chỉ đóng đơn của khoản nợ được chọn mà phân bổ lần này trả đủ phần
        // còn lại; đơn khác không bị ảnh hưởng (không FIFO).
        List<UUID> closed = List.of();
        if (debtOrderClose != null) {
            List<UUID> fullyPaid = new ArrayList<>();
            for (Allocation a : allocations) {
                ChargeRow charge = charges.get(a.chargeEntryId());
                if (charge.orderId() != null
                        && a.amount().compareTo(charge.remaining()) == 0)
                    fullyPaid.add(charge.orderId());
            }
            if (!fullyPaid.isEmpty())
                closed = debtOrderClose.closeFullyRepaidDebtOrders(
                        merchantId.toString(), customerId.toString(), fullyPaid);
        }
        return new DebtResult(repaymentId, balance(merchantId, customerId), false, closed, allocations);
    }

    /**
     * BCR-03: trả hàng đơn ghi nợ giảm đúng CHARGE của đơn gốc. Số điều chỉnh
     * = min(số hoàn duyệt, phần còn nợ của đơn); phần vượt do caller chi tiền
     * mặt. Ghi RETURN_ADJUSTMENT + allocation nguyên tử, idempotent theo case.
     */
    @Override
    @Transactional
    public DebtResult adjustForReturn(UUID merchantId, UUID actorMembershipId, UUID customerId,
                                      UUID orderId, UUID returnCaseId, BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("RETURN_ADJUSTMENT_AMOUNT_INVALID");
        requireCustomerOfMerchant(merchantId, customerId);
        lockCustomer(merchantId, customerId);
        String key = "RETURN_ADJ:" + returnCaseId;
        var existing = findByKey(merchantId, key);
        if (existing != null) {
            if (!"RETURN_ADJUSTMENT".equals(existing.entryType()) || !customerId.equals(existing.customerId())
                    || !orderId.equals(existing.orderId()))
                throw new IllegalArgumentException("DEBT_IDEMPOTENCY_PAYLOAD_MISMATCH");
            return new DebtResult(existing.id(), balance(merchantId, customerId), true,
                    List.of(), allocationsOf(existing.id()));
        }
        requireNoLegacyUnallocated(merchantId, customerId);
        var charges = jdbc.query(
                "SELECT c.id, c.order_id, c.amount, c.currency, "
                        + "COALESCE((SELECT SUM(a.amount) FROM finance_schema.customer_debt_allocations a "
                        + "WHERE a.charge_entry_id = c.id),0) "
                        + "FROM finance_schema.customer_debt_entries c "
                        + "WHERE c.merchant_id=? AND c.customer_id=? AND c.entry_type='CHARGE' AND c.order_id=? "
                        + "ORDER BY c.id FOR UPDATE OF c",
                (rs, i) -> new ChargeRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getBigDecimal(3), rs.getString(4), rs.getBigDecimal(5)),
                merchantId, customerId, orderId);
        if (charges.size() != 1) throw new IllegalArgumentException("RETURN_DEBT_CHARGE_NOT_FOUND");
        var charge = charges.get(0);
        BigDecimal adjusted = amount.min(charge.remaining().max(BigDecimal.ZERO));
        if (adjusted.signum() <= 0)
            return new DebtResult(null, balance(merchantId, customerId), false, List.of(), List.of());
        UUID entryId = insertEntry(merchantId, actorMembershipId, customerId, orderId,
                "RETURN_ADJUSTMENT", adjusted, key, "Điều chỉnh nợ do trả hàng " + returnCaseId, null);
        jdbc.update("INSERT INTO finance_schema.customer_debt_allocations"
                        + "(id,merchant_id,customer_id,repayment_entry_id,charge_entry_id,amount,currency) "
                        + "VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID(), merchantId, customerId, entryId, charge.id(), adjusted, charge.currency());
        return new DebtResult(entryId, balance(merchantId, customerId), false, List.of(),
                List.of(new Allocation(charge.id(), adjusted)));
    }

    /**
     * Phát hiện entry giảm nợ (REPAYMENT/RETURN_ADJUSTMENT) chưa được
     * phân bổ hết vào CHARGE — điển hình là repayment trước BCR-02.
     * balance() đã trừ các entry này nhưng remaining theo allocation thì
     * chưa, nên remaining bị thổi phồng: thu/điều chỉnh mới dựa trên
     * remaining có thể thu vượt công nợ thực tế hoặc đóng nhầm đơn.
     * Không tự FIFO, không sửa lịch sử: chặn giao dịch giảm nợ mới cho
     * tới khi người dùng phân bổ thủ công chính entry legacy đó
     * (allocateLegacyEntry) theo lựa chọn tường minh của họ.
     */
    public List<LegacyUnallocatedEntry> legacyUnallocated(UUID merchantId, UUID customerId) {
        requireCustomerOfMerchant(merchantId, customerId);
        return jdbc.query(
                "SELECT e.id, e.entry_type, e.amount, COALESCE(SUM(a.amount),0), e.currency, e.created_at::text "
                        + "FROM finance_schema.customer_debt_entries e "
                        + "LEFT JOIN finance_schema.customer_debt_allocations a ON a.repayment_entry_id = e.id "
                        + "WHERE e.merchant_id=? AND e.customer_id=? "
                        + "AND e.entry_type IN ('REPAYMENT','RETURN_ADJUSTMENT') "
                        + "GROUP BY e.id, e.entry_type, e.amount, e.currency, e.created_at "
                        + "HAVING e.amount - COALESCE(SUM(a.amount),0) > 0 "
                        + "ORDER BY e.created_at, e.id",
                (rs, i) -> new LegacyUnallocatedEntry(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getBigDecimal(3), rs.getBigDecimal(4),
                        rs.getBigDecimal(3).subtract(rs.getBigDecimal(4)),
                        rs.getString(5), rs.getString(6)),
                merchantId, customerId);
    }

    private BigDecimal legacyUnallocatedTotal(UUID merchantId, UUID customerId) {
        BigDecimal v = jdbc.queryForObject(
                "SELECT COALESCE(SUM(e.amount),0) - COALESCE((SELECT SUM(a.amount) "
                        + "FROM finance_schema.customer_debt_allocations a "
                        + "WHERE a.merchant_id=? AND a.customer_id=?),0) "
                        + "FROM finance_schema.customer_debt_entries e "
                        + "WHERE e.merchant_id=? AND e.customer_id=? "
                        + "AND e.entry_type IN ('REPAYMENT','RETURN_ADJUSTMENT')",
                BigDecimal.class, merchantId, customerId, merchantId, customerId);
        return v == null ? BigDecimal.ZERO : v;
    }

    private void requireNoLegacyUnallocated(UUID merchantId, UUID customerId) {
        BigDecimal legacy = legacyUnallocatedTotal(merchantId, customerId);
        if (legacy.signum() > 0)
            throw new IllegalStateException(
                    "LEGACY_DEBT_REPAYMENT_UNALLOCATED_RECONCILIATION_REQUIRED:" + legacy.toPlainString());
        if (legacy.signum() < 0)
            throw new IllegalStateException(
                    "DEBT_ALLOCATION_EXCEEDS_CREDIT_ENTRIES:" + legacy.toPlainString());
    }

    /**
     * Đối soát thủ công entry legacy: người dùng chọn tường minh CHARGE
     * và số tiền cho chính entry giảm nợ lịch sử đó (không FIFO, không
     * tạo entry/tiền mới, không ghi sổ lại). Tổng phân bổ lần này phải
     * bằng đúng phần chưa phân bổ còn lại của entry để đóng dứt điểm
     * một entry mỗi lần đối soát; allocation vẫn bị trigger V5_107/V5_108
     * kiểm tra loại và tổng theo entry/CHARGE ở DB.
     * Thứ tự khóa: advisory khách -> CHARGE theo id -> entry legacy,
     * nhất quán với repay/adjustForReturn (advisory trước, row lock sau)
     * nên ba luồng không deadlock chéo và không cùng qua kiểm tra
     * remaining: advisory xact lock tuần tự hóa mọi giao dịch giảm nợ
     * của cùng khách, kể cả khi trigger V5_108 khóa entry theo id.
     */
    @Transactional
    public RecordResult allocateLegacyEntry(UUID merchantId, UUID actorMembershipId, UUID customerId,
                                            UUID legacyEntryId, List<Allocation> allocations) {
        if (merchantId == null || customerId == null || legacyEntryId == null)
            throw new IllegalArgumentException("Thiếu Merchant/khách hàng/entry legacy");
        if (allocations == null || allocations.isEmpty())
            throw new IllegalArgumentException("Phải chọn thủ công khoản nợ để đối soát entry legacy");
        // validateAllocations kiểm trùng/>0; tổng khớp kiểm sau khi khóa entry.
        BigDecimal requested = allocations.stream()
                .map(a -> a == null || a.amount() == null ? BigDecimal.ZERO : a.amount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        validateAllocations(requested, allocations);
        requireCustomerOfMerchant(merchantId, customerId);
        lockCustomer(merchantId, customerId);
        Map<UUID, ChargeRow> charges = lockCharges(merchantId, customerId, allocations);
        var legacyRows = jdbc.query(
                "SELECT e.entry_type, e.amount, e.currency, "
                        + "COALESCE((SELECT SUM(a.amount) FROM finance_schema.customer_debt_allocations a "
                        + "WHERE a.repayment_entry_id = e.id),0) "
                        + "FROM finance_schema.customer_debt_entries e "
                        + "WHERE e.id=? AND e.merchant_id=? AND e.customer_id=? "
                        + "AND e.entry_type IN ('REPAYMENT','RETURN_ADJUSTMENT') FOR UPDATE OF e",
                (rs, i) -> new Object[]{rs.getString(1), rs.getBigDecimal(2),
                        rs.getString(3), rs.getBigDecimal(4)},
                legacyEntryId, merchantId, customerId);
        if (legacyRows.isEmpty())
            throw new IllegalArgumentException("LEGACY_DEBT_ENTRY_NOT_FOUND");
        BigDecimal unallocated = ((BigDecimal) legacyRows.get(0)[1])
                .subtract((BigDecimal) legacyRows.get(0)[3]);
        if (unallocated.signum() <= 0)
            throw new IllegalArgumentException("LEGACY_DEBT_ENTRY_ALREADY_ALLOCATED");
        if (requested.compareTo(unallocated) != 0)
            throw new IllegalArgumentException(
                    "LEGACY_DEBT_ALLOCATION_MUST_EQUAL_UNALLOCATED:" + unallocated.toPlainString());
        for (Allocation a : allocations) {
            ChargeRow charge = charges.get(a.chargeEntryId());
            if (charge == null)
                throw new IllegalArgumentException(
                        "BCR-02: khoản nợ không thuộc khách hàng này hoặc không còn mở");
            if (!"VND".equals(charge.currency()))
                throw new IllegalArgumentException("BCR-02: tiền tệ khoản nợ không hợp lệ");
            if (a.amount().compareTo(charge.remaining()) > 0)
                throw new IllegalArgumentException(
                        "BCR-02: phân bổ vượt số còn lại của khoản nợ đã chọn");
        }
        for (Allocation a : allocations) {
            jdbc.update("INSERT INTO finance_schema.customer_debt_allocations"
                            + "(id,merchant_id,customer_id,repayment_entry_id,charge_entry_id,amount,currency) "
                            + "VALUES (?,?,?,?,?,?,?)",
                    UUID.randomUUID(), merchantId, customerId, legacyEntryId,
                    a.chargeEntryId(), a.amount(), "VND");
        }
        List<UUID> closed = List.of();
        if (debtOrderClose != null) {
            List<UUID> fullyPaid = new ArrayList<>();
            for (Allocation a : allocations) {
                ChargeRow charge = charges.get(a.chargeEntryId());
                if (charge.orderId() != null
                        && a.amount().compareTo(charge.remaining()) == 0)
                    fullyPaid.add(charge.orderId());
            }
            if (!fullyPaid.isEmpty())
                closed = debtOrderClose.closeFullyRepaidDebtOrders(
                        merchantId.toString(), customerId.toString(), fullyPaid);
        }
        return new RecordResult(legacyEntryId, balance(merchantId, customerId), false, closed);
    }

    public List<OpenObligation> openObligations(UUID merchantId, UUID customerId) {
        requireCustomerOfMerchant(merchantId, customerId);
        return jdbc.query(
                "SELECT c.id, c.order_id, c.amount, COALESCE(SUM(a.amount),0), c.currency, c.note, c.created_at::text "
                        + "FROM finance_schema.customer_debt_entries c "
                        + "LEFT JOIN finance_schema.customer_debt_allocations a ON a.charge_entry_id = c.id "
                        + "WHERE c.merchant_id=? AND c.customer_id=? AND c.entry_type='CHARGE' "
                        + "GROUP BY c.id, c.order_id, c.amount, c.currency, c.note, c.created_at "
                        + "HAVING c.amount - COALESCE(SUM(a.amount),0) > 0 "
                        + "ORDER BY c.created_at, c.id",
                (rs, i) -> new OpenObligation(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getBigDecimal(3), rs.getBigDecimal(4),
                        rs.getBigDecimal(3).subtract(rs.getBigDecimal(4)),
                        rs.getString(5), rs.getString(6), rs.getString(7)),
                merchantId, customerId);
    }

    private Map<UUID, ChargeRow> lockCharges(UUID merchantId, UUID customerId,
                                             List<Allocation> allocations) {
        List<UUID> ids = allocations.stream().map(Allocation::chargeEntryId)
                .sorted(Comparator.comparing(UUID::toString)).toList();
        String placeholders = ids.stream().map(id -> "?").collect(Collectors.joining(","));
        List<Object> args = new ArrayList<>();
        args.add(merchantId); args.add(customerId); args.addAll(ids);
        var rows = jdbc.query(
                "SELECT c.id, c.order_id, c.amount, c.currency, "
                        + "COALESCE((SELECT SUM(a.amount) FROM finance_schema.customer_debt_allocations a "
                        + "WHERE a.charge_entry_id = c.id),0) "
                        + "FROM finance_schema.customer_debt_entries c "
                        + "WHERE c.merchant_id=? AND c.customer_id=? AND c.entry_type='CHARGE' "
                        + "AND c.id IN (" + placeholders + ") ORDER BY c.id FOR UPDATE OF c",
                (rs, i) -> new ChargeRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getBigDecimal(3), rs.getString(4), rs.getBigDecimal(5)),
                args.toArray());
        return rows.stream().collect(Collectors.toMap(ChargeRow::id, r -> r));
    }

    private record ExistingEntry(UUID id, UUID customerId, UUID orderId, String entryType,
                                 BigDecimal amount, UUID moneyAccountId) { }
    private ExistingEntry findByKey(UUID merchantId, String idempotencyKey) {
        var rows = jdbc.query(
                "SELECT id,customer_id,order_id,entry_type,amount,money_account_id "
                        + "FROM finance_schema.customer_debt_entries "
                        + "WHERE merchant_id=? AND idempotency_key=?",
                (rs, i) -> new ExistingEntry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getString(4), rs.getBigDecimal(5),
                        rs.getObject(6, UUID.class)),
                merchantId, idempotencyKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<Allocation> allocationsOf(UUID repaymentEntryId) {
        return jdbc.query(
                "SELECT charge_entry_id, amount FROM finance_schema.customer_debt_allocations "
                        + "WHERE repayment_entry_id=?",
                (rs, i) -> new Allocation(rs.getObject(1, UUID.class), rs.getBigDecimal(2)),
                repaymentEntryId);
    }

    private static boolean sameAllocations(List<Allocation> stored, List<Allocation> requested) {
        if (stored.size() != requested.size()) return false;
        Map<UUID, BigDecimal> byCharge = stored.stream()
                .collect(Collectors.toMap(Allocation::chargeEntryId, Allocation::amount));
        return requested.stream().allMatch(a -> byCharge.containsKey(a.chargeEntryId())
                && byCharge.get(a.chargeEntryId()).compareTo(a.amount()) == 0);
    }

    private UUID insertEntry(UUID merchantId, UUID actorMembershipId, UUID customerId, UUID orderId,
                             String entryType, BigDecimal amount, String idempotencyKey,
                             String note, UUID moneyAccountId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO finance_schema.customer_debt_entries"
                        + "(id,merchant_id,customer_id,order_id,entry_type,amount,idempotency_key,"
                        + "actor_membership_id,note,money_account_id) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, merchantId, customerId, orderId, entryType, amount, idempotencyKey,
                actorMembershipId, note, moneyAccountId);
        return id;
    }

    private void requireCustomerOfMerchant(UUID merchantId, UUID customerId) {
        // Không tin customerId client gửi: khách phải thuộc Merchant.
        if (customers != null && !customers.existsForMerchant(merchantId.toString(), customerId))
            throw new IllegalArgumentException("Khách hàng không thuộc Merchant hiện tại");
    }

    private void lockCustomer(UUID merchantId, UUID customerId) {
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?::text, 0))",
                Object.class, merchantId + ":" + customerId);
    }

    public BigDecimal balance(UUID merchantId, UUID customerId) {
        BigDecimal v = jdbc.queryForObject(
            "SELECT COALESCE(SUM(CASE WHEN entry_type='CHARGE' THEN amount ELSE -amount END),0) FROM finance_schema.customer_debt_entries WHERE merchant_id=? AND customer_id=?",
            BigDecimal.class, merchantId, customerId);
        return v == null ? BigDecimal.ZERO : v;
    }

    public List<Balance> balances(UUID merchantId) {
        // legacyUnallocatedAmount để UI cảnh báo đối soát thay vì hiện
        // remaining thổi phồng như thể thu tiếp được.
        return jdbc.query(
            "SELECT e.customer_id, SUM(CASE WHEN e.entry_type='CHARGE' THEN e.amount ELSE -e.amount END), COUNT(*), "
            + "COALESCE(SUM(CASE WHEN e.entry_type IN ('REPAYMENT','RETURN_ADJUSTMENT') THEN e.amount ELSE 0 END),0) "
            + "- COALESCE((SELECT SUM(a.amount) FROM finance_schema.customer_debt_allocations a "
            + "WHERE a.merchant_id=e.merchant_id AND a.customer_id=e.customer_id),0) "
            + "FROM finance_schema.customer_debt_entries e WHERE e.merchant_id=? "
            + "GROUP BY e.merchant_id, e.customer_id "
            + "HAVING SUM(CASE WHEN e.entry_type='CHARGE' THEN e.amount ELSE -e.amount END) <> 0 "
            + "OR COALESCE(SUM(CASE WHEN e.entry_type IN ('REPAYMENT','RETURN_ADJUSTMENT') THEN e.amount ELSE 0 END),0) "
            + "- COALESCE((SELECT SUM(a.amount) FROM finance_schema.customer_debt_allocations a "
            + "WHERE a.merchant_id=e.merchant_id AND a.customer_id=e.customer_id),0) <> 0 "
            + "ORDER BY 2 DESC",
            (rs, i) -> new Balance(rs.getObject(1, UUID.class), rs.getBigDecimal(2), rs.getLong(3),
                    rs.getBigDecimal(4)), merchantId);
    }

    public List<Entry> entries(UUID merchantId, UUID customerId) {
        return jdbc.query(
            "SELECT id,customer_id,order_id,entry_type,amount,currency,note,created_at::text FROM finance_schema.customer_debt_entries WHERE merchant_id=? AND customer_id=? ORDER BY created_at DESC LIMIT 200",
            (rs, i) -> new Entry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                    rs.getObject(3, UUID.class), rs.getString(4), rs.getBigDecimal(5),
                    rs.getString(6), rs.getString(7), rs.getString(8)), merchantId, customerId);
    }
}
