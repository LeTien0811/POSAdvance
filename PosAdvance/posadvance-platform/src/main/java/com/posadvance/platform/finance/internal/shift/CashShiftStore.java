package com.posadvance.platform.finance.internal.shift;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.*;
import java.util.*;

/**
 * Same local datasource/transaction as Finance. Never locks Order after the
 * cashier guard.
 */
@Repository
@RequiredArgsConstructor
public class CashShiftStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public void lock(String merchant, String store, String cashier) {
        jdbc.update("insert into finance_schema.cash_shift_guards values (?,?,?) on conflict do nothing", merchant,
                store, cashier);
        jdbc.queryForObject(
                "select cashier_id from finance_schema.cash_shift_guards where merchant_id=? and store_id=? and cashier_id=? for update",
                String.class, merchant, store, cashier);
    }

    public Optional<CashShiftView> get(UUID id) {
        return jdbc.query("select * from finance_schema.cash_shifts where id=?", row(), id).stream().findFirst();
    }

    public List<CashShiftView> list(String merchant, String store, String cashier, int page, int size) {
        return jdbc.query(
                "select * from finance_schema.cash_shifts where merchant_id=? and store_id=? and (cast(? as varchar) is null or cashier_id=?) order by opened_at desc,id desc limit ? offset ?",
                row(), merchant, store, cashier, cashier, size, (long) page * size);
    }

    public long count(String merchant, String store, String cashier) {
        return jdbc.queryForObject(
                "select count(*) from finance_schema.cash_shifts where merchant_id=? and store_id=? and (cast(? as varchar) is null or cashier_id=?)",
                Long.class, merchant, store, cashier, cashier);
    }

    public Optional<CashShiftView> findDate(String merchant, String store, String cashier, LocalDate date) {
        return jdbc.query(
                "select * from finance_schema.cash_shifts where merchant_id=? and store_id=? and cashier_id=? and business_date=?",
                row(), merchant, store, cashier, java.sql.Date.valueOf(date)).stream().findFirst();
    }

    public List<CashShiftView.Receipt> eligible(String merchant, String store, String cashier, Instant from,
            Instant to) {
        // Pre-rollout/history or missing event evidence cannot be silently counted as
        // zero.
        // Without an immutable receipt we cannot safely attribute this cash to any
        // cashier.
        boolean incomplete = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from finance_schema.payment_transactions p where p.store_id=? and p.status='SUCCESS' and p.payment_method='CASH' and p.created_at>=? and p.created_at<? and not exists(select 1 from finance_schema.cash_receipt_evidence r where r.payment_id=p.id))",
                Boolean.class, store, Timestamp.from(from), Timestamp.from(to)));
        if (incomplete)
            throw CashShiftService.conflict(
                    "Còn Payment CASH chưa có receipt evidence; cần đối soát/cutover trước khi kiểm tiền, không được suy tổng bằng 0");
        boolean invalid = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from finance_schema.cash_receipt_evidence r left join finance_schema.payment_transactions p on p.id=r.payment_id where r.merchant_id=? and r.store_id=? and r.cashier_id=? and r.occurred_at>=? and r.occurred_at<? and not r.requires_review and not exists(select 1 from finance_schema.cash_shift_allocations a where a.receipt_id=r.id) and (p.id is null or p.status<>'SUCCESS' or p.payment_method<>'CASH' or p.amount<>r.amount or p.store_id<>r.store_id or p.order_id<>r.order_id))",
                Boolean.class, merchant, store, cashier, Timestamp.from(from), Timestamp.from(to)));
        if (invalid)
            throw CashShiftService
                    .conflict("Payment/refund evidence đã thay đổi; cần đối soát riêng trước khi kiểm tiền");
        return jdbc.query(
                "select r.* from finance_schema.cash_receipt_evidence r where merchant_id=? and store_id=? and cashier_id=? and occurred_at>=? and occurred_at<? and not requires_review and not exists(select 1 from finance_schema.cash_shift_allocations a where a.receipt_id=r.id) order by occurred_at,id",
                (rs, n) -> new CashShiftView.Receipt(rs.getObject("id", UUID.class),
                        rs.getObject("payment_id", UUID.class), rs.getString("order_id"), rs.getBigDecimal("amount"),
                        rs.getTimestamp("occurred_at").toInstant(), rs.getString("currency_code")),
                merchant, store, cashier, Timestamp.from(from), Timestamp.from(to));
    }

    public void insert(CashShiftView s) {
        jdbc.update(
                "insert into finance_schema.cash_shifts(id,merchant_id,store_id,cashier_id,business_date,zone_id,period_start,period_end,status,revision,snapshot,evidence_hash,expected,opened_at,cash_breakdown) values (?,?,?,?,?,?,?,?,?,0,?::jsonb,?,?,?,?::jsonb)",
                s.id(), s.merchantId(), s.storeId(), s.cashierId(), java.sql.Date.valueOf(s.businessDate()), s.zoneId(),
                Timestamp.from(s.periodStart()), Timestamp.from(s.periodEnd()), s.status(), json(s.transactions()),
                s.evidenceHash(), s.expected(), Timestamp.from(s.openedAt()),
                s.cashPosition() == null ? null : json(s.cashPosition()));
    }

    public boolean update(CashShiftView s, long expectedRevision) {
        return jdbc.update(
                "update finance_schema.cash_shifts set status=?,revision=?,snapshot=?::jsonb,evidence_hash=?,expected=?,counted=?,variance=?,count_reason=?,closed_at=?,close_key=?,cash_breakdown=?::jsonb where id=? and revision=? and status='OPEN'",
                s.status(), s.revision(), json(s.transactions()), s.evidenceHash(), s.expected(), s.counted(),
                s.variance(), s.countReason(), s.closedAt() == null ? null : Timestamp.from(s.closedAt()), s.closeKey(),
                s.cashPosition() == null ? null : json(s.cashPosition()),
                s.id(), expectedRevision) == 1;
    }

    public void allocate(UUID shift, List<CashShiftView.Receipt> rows) {
        for (var r : rows)
            jdbc.update("insert into finance_schema.cash_shift_allocations(receipt_id,shift_id) values (?,?)", r.id(),
                    shift);
    }

    public boolean seenUpload(UUID shift, String hash) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from finance_schema.cash_shift_uploads where shift_id=? and file_hash=?)",
                Boolean.class, shift, hash));
    }

    public boolean pendingForPeriod(String merchant, String store, String cashier, Instant from, Instant to) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from finance_schema.cash_receipt_evidence where merchant_id=? and store_id=? and (cashier_id=? or cashier_id is null) and requires_review and occurred_at>=? and occurred_at<?)",
                Boolean.class, merchant, store, cashier, Timestamp.from(from), Timestamp.from(to)));
    }

    public record PendingReceipt(UUID id, String cashierId, String orderId,
            @com.fasterxml.jackson.databind.annotation.JsonSerialize(using = com.fasterxml.jackson.databind.ser.std.ToStringSerializer.class) @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) java.math.BigDecimal amount,
            @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) Instant occurredAt,
            String reason) {
    }

    public org.springframework.data.domain.Page<PendingReceipt> pending(String merchant, String store, String cashier,
            int page, int size) {
        String where = " from finance_schema.cash_receipt_evidence where merchant_id=? and store_id=? and (cast(? as varchar) is null or cashier_id=?) and requires_review";
        long count = jdbc.queryForObject("select count(*)" + where, Long.class, merchant, store, cashier, cashier);
        var rows = jdbc.query("select *" + where + " order by occurred_at desc,id desc limit ? offset ?",
                (rs, n) -> new PendingReceipt(rs.getObject("id", UUID.class), rs.getString("cashier_id"),
                        rs.getString("order_id"), rs.getBigDecimal("amount"),
                        rs.getTimestamp("occurred_at").toInstant(), rs.getString("review_reason")),
                merchant, store, cashier, cashier, size, (long) page * size);
        return new org.springframework.data.domain.PageImpl<>(rows,
                org.springframework.data.domain.PageRequest.of(page, size), count);
    }

    public void upload(UUID shift, String hash, String actor, UUID templateUsage, byte[] bytes) {
        jdbc.update("insert into finance_schema.cash_shift_uploads values (?,?,?,now(),?,?)", shift, hash, actor,
                templateUsage, bytes);
    }

    public Optional<byte[]> lastWorkbook(UUID shift) {
        return jdbc.query(
                "select content from finance_schema.cash_shift_uploads where shift_id=? and content is not null order by created_at desc,file_hash desc limit 1",
                (rs, n) -> rs.getBytes("content"), shift).stream().findFirst();
    }

    public List<CashShiftView.Review> reviews(UUID shift) {
        return jdbc.query("select * from finance_schema.cash_shift_reviews where shift_id=? order by created_at,id",
                (rs, n) -> new CashShiftView.Review(rs.getObject("id", UUID.class), shift, rs.getString("actor_id"),
                        rs.getString("decision"), rs.getString("reason"), rs.getLong("shift_revision"),
                        rs.getTimestamp("created_at").toInstant()),
                shift);
    }

    public void review(CashShiftView.Review r, String merchant) {
        jdbc.update("insert into finance_schema.cash_shift_reviews values (?,?,?,?,?,?,?,?)", r.id(), r.shiftId(),
                merchant, r.actorId(), r.decision(), r.reason(), r.shiftRevision(), Timestamp.from(r.createdAt()));
    }

    public void capture(UUID payment, String order, String merchant, String store, String cashier,
            java.math.BigDecimal amount, Instant at, String currency, String unresolved) {
        // This INSERT is serialized after the cashier guard. Even a pre-cutoff event
        // delivered
        // after close stays unassigned: its event timestamp must not rewrite a locked
        // snapshot.
        boolean late = cashier != null && Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from finance_schema.cash_shifts where merchant_id=? and store_id=? and cashier_id=? and status='LOCKED' and period_start<=? and period_end>?)",
                Boolean.class, merchant, store, cashier, Timestamp.from(at), Timestamp.from(at)));
        String reason = cashier == null ? "MISSING_CASHIER_ATTRIBUTION"
                : currency == null ? "MISSING_CURRENCY"
                        : unresolved != null ? unresolved : late ? "LATE_AFTER_LOCK" : "NONE";
        jdbc.update(
                "insert into finance_schema.cash_receipt_evidence(id,payment_id,order_id,merchant_id,store_id,cashier_id,amount,occurred_at,requires_review,currency_code,review_reason) values (?,?,?,?,?,?,?,?,?,?,?) on conflict(payment_id) do nothing",
                UUID.randomUUID(), payment, order, merchant, store, cashier, amount, Timestamp.from(at),
                !"NONE".equals(reason), currency, reason);
    }

    public record Funding(UUID id, UUID shiftId, String merchantId, String storeId, String cashierId,
            String kind, java.math.BigDecimal amount, String currencyCode, String giverId, String giverMembershipId,
            String sourceKey, String note, Instant proposedAt) {
    }

    public record FloatDefault(String merchantId, String storeId, long revision, java.math.BigDecimal amount,
            String currencyCode, String actorMembershipId, Instant configuredAt) {
    }

    public record PaidCash(UUID id, java.math.BigDecimal amount, UUID allocationId) {
    }

    public record Refund(UUID id, UUID caseId, String orderId, String merchantId, String storeId, UUID shiftId,
            java.math.BigDecimal amount, String currencyCode, String actorMembershipId, Instant confirmedAt) {
    }

    public List<CashLedgerEntry> cashEntries(UUID shift) {
        var rows = jdbc.query(
                "select * from finance_schema.cash_shift_cash_entries where shift_id=? order by confirmed_at,id limit 1001",
                (rs, n) -> new CashLedgerEntry(rs.getObject("id", UUID.class), shift, rs.getString("kind"),
                        rs.getBigDecimal("amount"), rs.getString("currency_code"), rs.getString("giver_id"),
                        rs.getString("recipient_id"), rs.getString("actor_membership_id"),
                        rs.getTimestamp("confirmed_at").toInstant(), rs.getObject("refund_transaction_id", UUID.class),
                        rs.getString("source_key"), rs.getString("note")),
                shift);
        if (rows.size() > 1000)
            throw CashShiftService.conflict("CASH_JOURNAL_SNAPSHOT_LIMIT_EXCEEDED");
        return rows;
    }

    public void cashEntry(CashShiftView shift, CashLedgerEntry e) {
        jdbc.update(
                "insert into finance_schema.cash_shift_cash_entries(id,shift_id,merchant_id,store_id,cashier_id,kind,amount,currency_code,giver_id,recipient_id,actor_membership_id,confirmed_at,refund_transaction_id,source_key,note) values(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                e.id(), shift.id(), shift.merchantId(), shift.storeId(), shift.cashierId(), e.kind(), e.amount(),
                e.currencyCode(), e.giverId(), e.recipientId(), e.actorMembershipId(), Timestamp.from(e.confirmedAt()),
                e.refundTransactionId(), e.sourceKey(), e.note());
    }

    public Optional<Funding> funding(UUID id) {
        return jdbc.query("select * from finance_schema.cash_shift_funding_proposals where id=?",
                (rs, n) -> new Funding(id, rs.getObject("shift_id", UUID.class), rs.getString("merchant_id"),
                        rs.getString("store_id"), rs.getString("cashier_id"), rs.getString("kind"),
                        rs.getBigDecimal("amount"), rs.getString("currency_code"), rs.getString("giver_id"),
                        rs.getString("giver_membership_id"), rs.getString("source_key"), rs.getString("note"),
                        rs.getTimestamp("proposed_at").toInstant()),
                id).stream().findFirst();
    }

    public void propose(Funding f) {
        jdbc.update(
                "insert into finance_schema.cash_shift_funding_proposals(id,shift_id,merchant_id,store_id,cashier_id,kind,amount,currency_code,giver_id,giver_membership_id,source_key,note,proposed_at) values(?,?,?,?,?,?,?,?,?,?,?,?,?)",
                f.id(), f.shiftId(), f.merchantId(), f.storeId(), f.cashierId(), f.kind(), f.amount(), f.currencyCode(),
                f.giverId(), f.giverMembershipId(), f.sourceKey(), f.note(), Timestamp.from(f.proposedAt()));
    }

    public boolean pendingFunding(UUID shift) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from finance_schema.cash_shift_funding_proposals f where f.shift_id=? and not exists(select 1 from finance_schema.cash_shift_cash_entries e where e.shift_id=f.shift_id and e.source_key='FUND:'||f.id::text))",
                Boolean.class, shift));
    }

    public List<Funding> fundingForShift(UUID shift) {
        var ids = jdbc.query(
                "select id from finance_schema.cash_shift_funding_proposals where shift_id=? order by proposed_at,id limit 1001",
                (rs, n) -> rs.getObject(1, UUID.class), shift);
        if (ids.size() > 1000)
            throw CashShiftService.conflict("FUNDING_LIST_LIMIT_EXCEEDED");
        return ids.stream().map(id -> funding(id).orElseThrow()).toList();
    }

    public List<PaidCash> paidCashForUpdate(String order, String store) {
        return jdbc.query(
                "select id,amount,allocation_id from finance_schema.payment_transactions where order_id=? and store_id=? and status='SUCCESS' and upper(payment_method)='CASH' order by id for update",
                (rs, n) -> new PaidCash(rs.getObject("id", UUID.class), rs.getBigDecimal("amount"), rs.getObject("allocation_id", UUID.class)), order, store);
    }

    public java.math.BigDecimal refundedAmount(UUID payment) {
        return jdbc.queryForObject(
                "select coalesce(sum(amount),0) from finance_schema.cash_refund_transactions where original_payment_id=?",
                java.math.BigDecimal.class, payment);
    }

    /** 6A-5b: tong tien mat da hoan cua mot don qua moi case (tran tong don). */
    public java.math.BigDecimal refundedForOrder(String order, String merchant, String store) {
        return jdbc.queryForObject(
                "select coalesce(sum(amount),0) from finance_schema.cash_refund_transactions where order_id=? and merchant_id=? and store_id=?",
                java.math.BigDecimal.class, order, merchant, store);
    }

    public Optional<Refund> refund(UUID caseId, String merchant, String store) {
        return jdbc.query(
                "select * from finance_schema.cash_refund_transactions where return_case_id=? and merchant_id=? and store_id=?",
                (rs, n) -> new Refund(rs.getObject("id", UUID.class), caseId, rs.getString("order_id"), merchant, store,
                        rs.getObject("shift_id", UUID.class), rs.getBigDecimal("amount"), rs.getString("currency_code"),
                        rs.getString("actor_membership_id"), rs.getTimestamp("confirmed_at").toInstant()),
                caseId, merchant, store).stream().findFirst();
    }

    public void refund(CashShiftView shift, Refund f, UUID payment) {
        jdbc.update(
                "insert into finance_schema.cash_refund_transactions(id,return_case_id,order_id,merchant_id,store_id,shift_id,cashier_id,original_payment_id,amount,currency_code,actor_membership_id,confirmed_at) values(?,?,?,?,?,?,?,?,?,?,?,?)",
                f.id(), f.caseId(), f.orderId(), f.merchantId(), f.storeId(), f.shiftId(), shift.cashierId(), payment,
                f.amount(), f.currencyCode(), f.actorMembershipId(), Timestamp.from(f.confirmedAt()));
    }

    public void lockFloatDefaults(String merchant, String store) {
        jdbc.update(
                "insert into finance_schema.cash_float_setting_guards(merchant_id,store_id) values(?,?) on conflict do nothing",
                merchant, store);
        jdbc.queryForObject(
                "select store_id from finance_schema.cash_float_setting_guards where merchant_id=? and store_id=? for update",
                String.class, merchant, store);
    }

    public Optional<FloatDefault> floatDefault(String merchant, String store) {
        return jdbc.query(
                "select * from finance_schema.cash_float_default_versions where merchant_id=? and store_id=? order by revision desc limit 1",
                (rs, n) -> new FloatDefault(merchant, store, rs.getLong("revision"), rs.getBigDecimal("amount"),
                        rs.getString("currency_code"), rs.getString("actor_membership_id"),
                        rs.getTimestamp("configured_at").toInstant()),
                merchant, store).stream().findFirst();
    }

    public void floatDefault(FloatDefault f) {
        jdbc.update(
                "insert into finance_schema.cash_float_default_versions(merchant_id,store_id,revision,amount,currency_code,actor_membership_id,configured_at) values(?,?,?,?,?,?,?)",
                f.merchantId(), f.storeId(), f.revision(), f.amount(), f.currencyCode(), f.actorMembershipId(),
                Timestamp.from(f.configuredAt()));
    }

    private CashPosition cashPosition(String value) {
        if (value == null)
            return null; // legacy immutable snapshots carry no invented funding breakdown
        try {
            return mapper.readValue(value, CashPosition.class);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Invalid stored cash breakdown", ex);
        }
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("Invalid cash evidence", ex);
        }
    }

    private RowMapper<CashShiftView> row() {
        return (rs, n) -> {
            List<CashShiftView.Receipt> lines;
            try {
                lines = mapper.readValue(rs.getString("snapshot"), new TypeReference<>() {
                });
            } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
                throw new IllegalStateException("Invalid stored cash evidence", ex);
            }
            var closed = rs.getTimestamp("closed_at");
            return new CashShiftView(rs.getObject("id", UUID.class), rs.getString("merchant_id"),
                    rs.getString("store_id"), rs.getString("cashier_id"), rs.getDate("business_date").toLocalDate(),
                    rs.getString("zone_id"),
                    rs.getTimestamp("period_start").toInstant(), rs.getTimestamp("period_end").toInstant(),
                    rs.getString("status"), rs.getLong("revision"), lines, rs.getString("evidence_hash"),
                    rs.getBigDecimal("expected"), rs.getBigDecimal("counted"), rs.getBigDecimal("variance"),
                    rs.getString("count_reason"), rs.getTimestamp("opened_at").toInstant(),
                    closed == null ? null : closed.toInstant(), rs.getObject("close_key", UUID.class),
                    cashPosition(rs.getString("cash_breakdown")));
        };
    }
}
