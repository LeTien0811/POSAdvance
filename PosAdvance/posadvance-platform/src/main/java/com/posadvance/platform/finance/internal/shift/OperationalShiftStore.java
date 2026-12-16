package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.common.context.CurrentActorContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class OperationalShiftStore {
    private final JdbcTemplate jdbc;

    record Shift(UUID id, String storeId, String membershipId, String membershipDomain, String subjectId,
            String status, String openedBy, OffsetDateTime openedAt, OffsetDateTime authorizedUntil,
            String closingBy, OffsetDateTime closingAt, String closedBy, OffsetDateTime closedAt,
            UUID cashShiftId, long version, String workingId, String openRequestId) {
        /** Constructor tương thích cho các unit test không truyền deadline/workingId. */
        Shift(UUID id, String storeId, String membershipId, String membershipDomain, String subjectId,
                String status, String openedBy, OffsetDateTime openedAt, String closingBy, OffsetDateTime closingAt,
                String closedBy, OffsetDateTime closedAt, UUID cashShiftId, long version) {
            this(id, storeId, membershipId, membershipDomain, subjectId, status, openedBy, openedAt,
                    openedAt == null ? null : openedAt.plusHours(8),
                    closingBy, closingAt, closedBy, closedAt, cashShiftId, version, null, null);
        }
    }

    record ExtensionAudit(UUID id, UUID shiftId, String merchantId, String storeId, String membershipId,
            String membershipDomain, String staffSubjectId, String extendedBySubject,
            String extendedByMembershipId, OffsetDateTime previousAuthorizedUntil,
            OffsetDateTime newAuthorizedUntil, String reason, long previousVersion,
            long newVersion, String idempotencyKey, OffsetDateTime extendedAt) {}

    Optional<Shift> current(CurrentActorContext actor, String store, boolean lock) {
        return jdbc.query("""
                SELECT * FROM finance_schema.operational_shift
                WHERE merchant_id = ? AND store_id = ? AND membership_id = ? AND membership_domain = ?
                  AND working_id = ? AND subject_id = ? AND status IN ('OPEN', 'CLOSING')
                """ + (lock ? " FOR SHARE" : ""), (rs, row) -> view(rs),
                actor.merchantId(), store, actor.membershipId(), actor.membershipDomain().name(),
                actor.workingId(), actor.subject()).stream().findFirst();
    }

    List<Shift> list(String merchant, String store, boolean backlogOnly, int offset) {
        String filter = backlogOnly ? " AND status IN ('OPEN', 'CLOSING') " : " ";
        return jdbc.query("""
                SELECT * FROM finance_schema.operational_shift
                WHERE merchant_id = ? AND store_id = ?
                """ + filter + "ORDER BY opened_at DESC, id LIMIT 50 OFFSET ?",
                (rs, row) -> view(rs), merchant, store, offset);
    }

    Optional<Shift> findByOpenRequest(String merchant, String store, String requestId) {
        return jdbc.query("""
                SELECT * FROM finance_schema.operational_shift
                WHERE merchant_id = ? AND store_id = ? AND open_request_id = ?
                """, (rs, row) -> view(rs), merchant, store, requestId).stream().findFirst();
    }

    boolean open(UUID id, CurrentActorContext target, String manager) {
        return open(id, target, manager, OffsetDateTime.now(ZoneOffset.UTC),
                OffsetDateTime.now(ZoneOffset.UTC).plusHours(8), null);
    }

    boolean open(UUID id, CurrentActorContext target, String manager, OffsetDateTime openedAt,
            OffsetDateTime authorizedUntil, String openRequestId) {
        return jdbc.update("""
                INSERT INTO finance_schema.operational_shift
                    (id, merchant_id, store_id, membership_id, membership_domain, working_id,
                     subject_id, status, opened_by, opened_at, authorized_until, open_request_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'OPEN', ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, id, target.merchantId(), target.storeId(), target.membershipId(),
                target.membershipDomain().name(), target.workingId(), target.subject(), manager,
                openedAt.withOffsetSameInstant(ZoneOffset.UTC),
                authorizedUntil == null ? null : authorizedUntil.withOffsetSameInstant(ZoneOffset.UTC),
                openRequestId) == 1;
    }

    Optional<Shift> lock(String merchant, String store, UUID id) {
        return jdbc.query("""
                SELECT * FROM finance_schema.operational_shift
                WHERE merchant_id = ? AND store_id = ? AND id = ? FOR UPDATE
                """, (rs, row) -> view(rs), merchant, store, id).stream().findFirst();
    }

    Optional<Shift> find(String merchant, String store, UUID id) {
        return jdbc.query("""
                SELECT * FROM finance_schema.operational_shift
                WHERE merchant_id = ? AND store_id = ? AND id = ?
                """, (rs, row) -> view(rs), merchant, store, id).stream().findFirst();
    }

    boolean extend(UUID id, OffsetDateTime newAuthorizedUntil, long expectedVersion) {
        return jdbc.update("""
                UPDATE finance_schema.operational_shift
                SET authorized_until = ?, version = version + 1
                WHERE id = ? AND status = 'OPEN' AND version = ?
                """, newAuthorizedUntil.withOffsetSameInstant(ZoneOffset.UTC), id, expectedVersion) == 1;
    }

    Optional<ExtensionAudit> findExtensionByIdempotencyKey(UUID shiftId, String idempotencyKey) {
        return jdbc.query("""
                SELECT * FROM finance_schema.operational_shift_extension_audit
                WHERE shift_id = ? AND idempotency_key = ?
                """, (rs, row) -> auditView(rs), shiftId, idempotencyKey).stream().findFirst();
    }

    void insertExtensionAudit(ExtensionAudit audit) {
        jdbc.update("""
                INSERT INTO finance_schema.operational_shift_extension_audit
                    (id, shift_id, merchant_id, store_id, membership_id, membership_domain,
                     staff_subject_id, extended_by_subject, extended_by_membership_id,
                     previous_authorized_until, new_authorized_until, reason,
                     previous_version, new_version, idempotency_key, extended_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                audit.id(), audit.shiftId(), audit.merchantId(), audit.storeId(), audit.membershipId(),
                audit.membershipDomain(), audit.staffSubjectId(), audit.extendedBySubject(),
                audit.extendedByMembershipId(),
                audit.previousAuthorizedUntil() == null ? null : audit.previousAuthorizedUntil().withOffsetSameInstant(ZoneOffset.UTC),
                audit.newAuthorizedUntil().withOffsetSameInstant(ZoneOffset.UTC), audit.reason(),
                audit.previousVersion(), audit.newVersion(), audit.idempotencyKey(),
                audit.extendedAt().withOffsetSameInstant(ZoneOffset.UTC));
    }

    List<ExtensionAudit> listExtensions(String merchant, String store, UUID shiftId) {
        return jdbc.query("""
                SELECT * FROM finance_schema.operational_shift_extension_audit
                WHERE merchant_id = ? AND store_id = ? AND shift_id = ?
                ORDER BY extended_at DESC, id DESC
                """, (rs, row) -> auditView(rs), merchant, store, shiftId);
    }

    void startClosing(UUID id, String manager) {
        startClosing(id, manager, OffsetDateTime.now(ZoneOffset.UTC));
    }

    void startClosing(UUID id, String manager, OffsetDateTime closingAt) {
        jdbc.update("""
                UPDATE finance_schema.operational_shift SET status = 'CLOSING', closing_at = ?,
                       closing_by = ?, version = version + 1 WHERE id = ?
                """, closingAt.withOffsetSameInstant(ZoneOffset.UTC), manager, id);
    }

    void close(UUID id, String manager, UUID cashShiftId) {
        close(id, manager, cashShiftId, OffsetDateTime.now(ZoneOffset.UTC));
    }

    void close(UUID id, String manager, UUID cashShiftId, OffsetDateTime closedAt) {
        jdbc.update("""
                UPDATE finance_schema.operational_shift SET status = 'CLOSED', closed_at = ?,
                       closed_by = ?, cash_shift_id = ?, version = version + 1 WHERE id = ?
                """, closedAt.withOffsetSameInstant(ZoneOffset.UTC), manager, cashShiftId, id);
    }

    boolean cashReconciled(String merchant, Shift shift, UUID cashShiftId) {
        // Khoản thu ngoài kỳ hoặc chưa được phân bổ vẫn chặn xác nhận.
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT ((CAST(? AS uuid) IS NULL AND NOT EXISTS (
                    SELECT 1 FROM finance_schema.cash_shifts s
                    WHERE s.merchant_id = ? AND s.store_id = ? AND s.cashier_id = ?
                      AND s.status = 'OPEN' AND s.period_end > ?
                )) OR EXISTS (
                    SELECT 1 FROM finance_schema.cash_shifts s
                    WHERE s.id = CAST(? AS uuid) AND s.merchant_id = ? AND s.store_id = ?
                      AND s.cashier_id = ? AND s.status = 'LOCKED'
                      AND s.period_start < ? AND s.period_end > ?
                )) AND NOT EXISTS (
                    SELECT 1 FROM finance_schema.payment_transactions p
                    WHERE p.store_id = ? AND p.status = 'SUCCESS' AND p.payment_method = 'CASH'
                      AND p.created_at >= ? AND NOT EXISTS (
                        SELECT 1 FROM finance_schema.cash_receipt_evidence r WHERE r.payment_id = p.id
                      )
                ) AND NOT EXISTS (
                    SELECT 1 FROM finance_schema.cash_receipt_evidence r
                    WHERE r.merchant_id = ? AND r.store_id = ?
                      AND (r.cashier_id = ? OR r.cashier_id IS NULL) AND r.occurred_at >= ?
                      AND (r.requires_review OR NOT EXISTS (
                        SELECT 1 FROM finance_schema.cash_shift_allocations a
                        JOIN finance_schema.cash_shifts s ON s.id = a.shift_id
                        WHERE a.receipt_id = r.id AND s.id = CAST(? AS uuid) AND s.status = 'LOCKED'
                      ))
                )
                """, Boolean.class, cashShiftId, merchant, shift.storeId(), shift.subjectId(), shift.openedAt(),
                cashShiftId, merchant, shift.storeId(), shift.subjectId(), shift.closingAt(), shift.openedAt(),
                shift.storeId(), shift.openedAt(), merchant, shift.storeId(), shift.subjectId(), shift.openedAt(), cashShiftId));
    }

    private Shift view(ResultSet rs) throws SQLException {
        return new Shift(
                rs.getObject("id", UUID.class),
                rs.getString("store_id"),
                rs.getString("membership_id"),
                rs.getString("membership_domain"),
                rs.getString("subject_id"),
                rs.getString("status"),
                rs.getString("opened_by"),
                rs.getObject("opened_at", OffsetDateTime.class),
                rs.getObject("authorized_until", OffsetDateTime.class),
                rs.getString("closing_by"),
                rs.getObject("closing_at", OffsetDateTime.class),
                rs.getString("closed_by"),
                rs.getObject("closed_at", OffsetDateTime.class),
                rs.getObject("cash_shift_id", UUID.class),
                rs.getLong("version"),
                rs.getString("working_id"),
                rs.getString("open_request_id"));
    }

    private ExtensionAudit auditView(ResultSet rs) throws SQLException {
        return new ExtensionAudit(
                rs.getObject("id", UUID.class),
                rs.getObject("shift_id", UUID.class),
                rs.getString("merchant_id"),
                rs.getString("store_id"),
                rs.getString("membership_id"),
                rs.getString("membership_domain"),
                rs.getString("staff_subject_id"),
                rs.getString("extended_by_subject"),
                rs.getString("extended_by_membership_id"),
                rs.getObject("previous_authorized_until", OffsetDateTime.class),
                rs.getObject("new_authorized_until", OffsetDateTime.class),
                rs.getString("reason"),
                rs.getLong("previous_version"),
                rs.getLong("new_version"),
                rs.getString("idempotency_key"),
                rs.getObject("extended_at", OffsetDateTime.class));
    }
}
