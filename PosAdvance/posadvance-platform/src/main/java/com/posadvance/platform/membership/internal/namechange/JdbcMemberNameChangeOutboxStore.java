package com.posadvance.platform.membership.internal.namechange;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Triển khai JDBC cho outbox đổi tên, dùng TransactionTemplate để mọi
 * transaction đều ngắn và không bao quanh lời gọi Keycloak.
 */
@Component
class JdbcMemberNameChangeOutboxStore implements MemberNameChangeOutboxStore {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    JdbcMemberNameChangeOutboxStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public List<ClaimedNameChange> claimBatch(int limit, Duration lease) {
        return transactions.execute(status -> jdbc.query("""
                UPDATE membership_schema.member_name_change_outbox AS o
                SET claimed_at = clock_timestamp(), claim_token = gen_random_uuid(),
                    updated_at = clock_timestamp()
                WHERE o.outbox_id IN (
                    SELECT outbox_id FROM membership_schema.member_name_change_outbox
                    WHERE status = 'PENDING'
                      AND (next_attempt_at IS NULL OR next_attempt_at <= clock_timestamp())
                      AND (claimed_at IS NULL OR claimed_at < clock_timestamp() - make_interval(secs => ?))
                    ORDER BY next_attempt_at NULLS FIRST, created_at
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED
                )
                RETURNING o.outbox_id, o.membership_id, o.subject, o.name_change_seq,
                          o.old_first_name, o.old_last_name, o.new_first_name, o.new_last_name,
                          o.attempt_count, o.actor_membership_id, o.reason, o.correlation_id, o.claim_token, o.actor_domain
                """,
                (rs, row) -> new ClaimedNameChange(
                        rs.getObject("outbox_id", UUID.class),
                        rs.getString("membership_id"),
                        rs.getString("subject"),
                        rs.getLong("name_change_seq"),
                        rs.getString("old_first_name"),
                        rs.getString("old_last_name"),
                        rs.getString("new_first_name"),
                        rs.getString("new_last_name"),
                        rs.getInt("attempt_count"),
                        rs.getString("actor_membership_id"),
                        rs.getString("reason"),
                        rs.getString("correlation_id"),
                        rs.getObject("claim_token", UUID.class),
                        rs.getString("actor_domain")),
                lease.toSeconds(), limit));
    }

    @Override
    public boolean markSynced(ClaimedNameChange claim) {
        Boolean result = transactions.execute(status -> {
            // Thứ tự khóa bắt buộc chống deadlock AB-BA với MB-03:
            // khóa Membership TRƯỚC, sau đó mới cập nhật có điều kiện outbox.
            List<String[]> member = jdbc.query("""
                    SELECT first_name, last_name, email, full_name FROM membership_schema.membership
                    WHERE membership_id = ? FOR UPDATE
                    """,
                    (rs, row) -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)},
                    claim.membershipId());
            if (member.isEmpty()) {
                // Membership không tồn tại là dữ liệu hỏng: FAILED vĩnh viễn + audit.
                int updated = failOutbox(claim, "MEMBERSHIP_NOT_FOUND");
                if (updated == 0) {
                    status.setRollbackOnly();
                    return false;
                }
                insertAudit(claim, "NAME_SYNC_FAILED", "FAILED",
                        claim.oldFirstName(), claim.oldLastName());
                return true;
            }
            int updated = jdbc.update("""
                    UPDATE membership_schema.member_name_change_outbox
                    SET status = 'SYNCED', synced_at = clock_timestamp(),
                        attempt_count = attempt_count + 1, last_error = NULL,
                        next_attempt_at = NULL, claimed_at = NULL, claim_token = NULL,
                        updated_at = clock_timestamp()
                    WHERE outbox_id = ? AND status = 'PENDING' AND claim_token = ?
                    """, claim.outboxId(), claim.claimToken());
            if (updated == 0) {
                // Claim không còn khớp: rollback toàn bộ transaction.
                status.setRollbackOnly();
                return false;
            }
            String fullName = (claim.newLastName() + " " + claim.newFirstName()).strip();
            jdbc.update("""
                    UPDATE membership_schema.membership
                    SET first_name = ?, last_name = ?, full_name = ?,
                        name_synced_at = clock_timestamp(), updated_at = clock_timestamp(),
                        version = version + CASE
                            WHEN first_name IS DISTINCT FROM ? OR last_name IS DISTINCT FROM ? THEN 1
                            ELSE 0 END
                    WHERE membership_id = ?
                    """,
                    claim.newFirstName(), claim.newLastName(), fullName,
                    claim.newFirstName(), claim.newLastName(), claim.membershipId());
            insertAudit(claim, "NAME_SYNC", "SYNCED", member.get(0)[0], member.get(0)[1]);
            // MB-05: enqueue làm mới JWT cùng transaction SYNCED, dedupe theo correlation.
            jdbc.update("""
                    INSERT INTO membership_schema.member_session_refresh_outbox (
                        refresh_id, subject, correlation_id, name_change_seq, status,
                        attempt_count, next_attempt_at)
                    VALUES (gen_random_uuid(), ?, ?, ?, 'PENDING', 0, NULL)
                    ON CONFLICT (correlation_id) DO NOTHING
                    """, claim.subject(), claim.correlationId(), claim.nameChangeSeq());
            // MB-05: mail Tên chỉ khi SYNCED (FAILED im lặng), cùng transaction.
            if (!claim.membershipId().equals(claim.actorMembershipId())) {
                String actorName = null;
                if (!"SYSTEM".equals(claim.actorDomain())) {
                    java.util.List<String> names = jdbc.query("""
                            SELECT full_name FROM membership_schema.membership
                            WHERE membership_id = ?
                            """, (rs, row) -> rs.getString(1), claim.actorMembershipId());
                    actorName = names.isEmpty() ? null : names.get(0);
                }
                com.posadvance.platform.membership.internal.basicinfo.MemberProfileMailQueue
                        .enqueueName(jdbc, claim.correlationId(), claim.membershipId(),
                                member.get(0)[2], fullName,
                                com.posadvance.platform.membership.internal.basicinfo
                                        .MemberProfileMailQueue.actorDisplay(
                                                claim.actorDomain(), actorName),
                                (claim.oldLastName() + " " + claim.oldFirstName()).strip(),
                                fullName, claim.reason());
            }
            return true;
        });
        return Boolean.TRUE.equals(result);
    }

    @Override
    public void markTransientFailure(ClaimedNameChange claim, String errorCode,
                                     Duration retryDelay, boolean exhausted) {
        transactions.executeWithoutResult(status -> {
            if (exhausted) {
                if (failOutbox(claim, errorCode + "_EXHAUSTED") > 0) {
                    insertAudit(claim, "NAME_SYNC_FAILED", "FAILED",
                            claim.oldFirstName(), claim.oldLastName());
                }
                return;
            }
            jdbc.update("""
                    UPDATE membership_schema.member_name_change_outbox
                    SET attempt_count = attempt_count + 1, last_error = ?,
                        next_attempt_at = ?, claimed_at = NULL, claim_token = NULL,
                        updated_at = clock_timestamp()
                    WHERE outbox_id = ? AND status = 'PENDING' AND claim_token = ?
                    """,
                    errorCode, Timestamp.from(Instant.now().plus(retryDelay)),
                    claim.outboxId(), claim.claimToken());
        });
    }

    @Override
    public void markPermanentFailure(ClaimedNameChange claim, String errorCode) {
        transactions.executeWithoutResult(status -> {
            if (failOutbox(claim, errorCode) > 0) {
                insertAudit(claim, "NAME_SYNC_FAILED", "FAILED",
                        claim.oldFirstName(), claim.oldLastName());
            }
        });
    }

    @Override
    public void releaseClaim(ClaimedNameChange claim) {
        transactions.executeWithoutResult(status -> jdbc.update("""
                UPDATE membership_schema.member_name_change_outbox
                SET claimed_at = NULL, claim_token = NULL, updated_at = clock_timestamp()
                WHERE outbox_id = ? AND status = 'PENDING' AND claim_token = ?
                """, claim.outboxId(), claim.claimToken()));
    }

    private int failOutbox(ClaimedNameChange claim, String errorCode) {
        return jdbc.update("""
                UPDATE membership_schema.member_name_change_outbox
                SET status = 'FAILED', attempt_count = attempt_count + 1, last_error = ?,
                    next_attempt_at = NULL, claimed_at = NULL, claim_token = NULL,
                    updated_at = clock_timestamp()
                WHERE outbox_id = ? AND status = 'PENDING' AND claim_token = ?
                """, errorCode, claim.outboxId(), claim.claimToken());
    }

    // Audit poller: actor_domain SYSTEM, actor là người yêu cầu gốc từ outbox.
    private void insertAudit(ClaimedNameChange claim, String action, String syncStatus,
                             String beforeFirstName, String beforeLastName) {
        jdbc.update("""
                INSERT INTO membership_schema.member_profile_audit (
                    audit_id, membership_id, subject, actor_membership_id, actor_domain,
                    action, before_first_name, after_first_name, before_last_name, after_last_name,
                    reason, name_change_seq, sync_status, correlation_id, outbox_id)
                VALUES (gen_random_uuid(), ?, ?, ?, 'SYSTEM', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                claim.membershipId(), claim.subject(), claim.actorMembershipId(), action,
                beforeFirstName, claim.newFirstName(), beforeLastName, claim.newLastName(),
                claim.reason(), claim.nameChangeSeq(), syncStatus,
                claim.correlationId(), claim.outboxId());
    }
}
