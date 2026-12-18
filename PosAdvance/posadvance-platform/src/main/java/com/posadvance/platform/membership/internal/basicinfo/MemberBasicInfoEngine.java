package com.posadvance.platform.membership.internal.basicinfo;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.posadvance.platform.common.exception.BusinessException;

/**
 * Engine kỹ thuật sửa thông tin cơ bản member (MB-03), dùng chung cho
 * System Portal và sau này Customer Portal (MB-06) để không copy-paste.
 * Engine không biết luật portal: caller truyền command trung lập và
 * postLockGuard kiểm tra quyền ngay sau khi khóa dòng Membership.
 * Thứ tự khóa cố định khớp poller MB-02: Membership trước, outbox sau.
 */
@Component
public class MemberBasicInfoEngine {

    static final Pattern PHONE_PATTERN = Pattern.compile("^0(3|5|7|8|9)\\d{8}$");
    static final int MAX_NAME_LENGTH = 100;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public MemberBasicInfoEngine(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** Ảnh chụp member sau khi khóa dòng, đưa cho postLockGuard kiểm tra. */
    public record LockedMember(String membershipId, String subject, String firstName,
            String lastName, String phone, String status, long version) {
    }

    public record NameSyncState(String status, Long nameChangeSeq, Integer attemptCount,
            String lastError, Instant updatedAt, String newFirstName, String newLastName) {
        static NameSyncState none() {
            return new NameSyncState("NONE", null, null, null, null, null, null);
        }
    }

    public record MemberDetail(String membershipId, String subject, String firstName,
            String lastName, String fullName, String email, String phone, String status,
            String statusOrigin, Instant suspendedUntil, String statusReason,
            long version, Instant nameSyncedAt, NameSyncState nameSync) {
    }

    public record UpdateCommand(String membershipId, String actorDomain, String actorMembershipId,
            String firstName, String lastName, String phone, Long expectedVersion, String reason,
            Consumer<LockedMember> postLockGuard) {
    }

    public record UpdateResult(String membershipId, long version, String phoneStatus,
            String nameSyncStatus, Long nameChangeSeq) {
    }

    public record RetryCommand(String membershipId, String actorDomain, String actorMembershipId,
            Long expectedNameChangeSeq, String reason, Consumer<LockedMember> postLockGuard) {
    }

    public record RetryResult(String membershipId, String nameSyncStatus, long nameChangeSeq,
            int attemptCount) {
    }

    private record OutboxRow(UUID outboxId, long seq, String status, int attemptCount,
            String lastError, Instant updatedAt, String newFirstName, String newLastName) {
    }

    /** Chi tiết mới nhất cho modal; không ghi audit. */
    public MemberDetail detail(String membershipId) {
        List<MemberDetail> rows = jdbc.query("""
                SELECT membership_id, subject, first_name, last_name, full_name, email,
                       phone, status, status_origin, suspended_until, status_reason,
                       version, name_synced_at
                FROM membership_schema.membership WHERE membership_id = ?
                """, (rs, row) -> new MemberDetail(
                        rs.getString("membership_id"), rs.getString("subject"),
                        rs.getString("first_name"), rs.getString("last_name"),
                        rs.getString("full_name"), rs.getString("email"),
                        rs.getString("phone"), rs.getString("status"),
                        rs.getString("status_origin"),
                        instant(rs.getTimestamp("suspended_until")),
                        rs.getString("status_reason"),
                        rs.getLong("version"), instant(rs.getTimestamp("name_synced_at")),
                        NameSyncState.none()), membershipId);
        if (rows.isEmpty()) {
            throw error("MEMBER_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        MemberDetail base = rows.get(0);
        OutboxRow latest = latestOutbox(base.subject());
        NameSyncState sync = latest == null ? NameSyncState.none()
                : new NameSyncState(latest.status(), latest.seq(), latest.attemptCount(),
                        latest.lastError(), latest.updatedAt(),
                        latest.newFirstName(), latest.newLastName());
        return new MemberDetail(base.membershipId(), base.subject(), base.firstName(),
                base.lastName(), base.fullName(), base.email(), base.phone(), base.status(),
                base.statusOrigin(), base.suspendedUntil(), base.statusReason(),
                base.version(), base.nameSyncedAt(), sync);
    }


    /**
     * Sửa Tên + SĐT atomic trong một transaction: khóa Membership trước,
     * postLockGuard, expectedVersion, chuẩn hóa/trùng SĐT, outbox đổi tên,
     * audit. SĐT lỗi/trùng/PENDING/version lệch hủy toàn bộ.
     */
    public UpdateResult update(UpdateCommand cmd) {
        String firstName = normalizeName(cmd.firstName());
        String lastName = normalizeName(cmd.lastName());
        if (firstName == null || lastName == null
                || firstName.length() > MAX_NAME_LENGTH
                || lastName.length() > MAX_NAME_LENGTH) {
            throw error("MEMBER_NAME_INVALID", HttpStatus.BAD_REQUEST);
        }
        String phone = normalizePhone(cmd.phone());
        if (phone != null && !PHONE_PATTERN.matcher(phone).matches()) {
            throw error("MEMBER_PHONE_INVALID", HttpStatus.BAD_REQUEST);
        }
        if (cmd.expectedVersion() == null) {
            throw error("MEMBER_VERSION_CONFLICT", HttpStatus.BAD_REQUEST);
        }
        try {
            return transactions.execute(status -> doUpdate(cmd, firstName, lastName, phone));
        } catch (DataIntegrityViolationException ex) {
            // Race partial unique index SĐT hoặc một PENDING/subject.
            String msg = String.valueOf(ex.getMostSpecificCause().getMessage());
            if (msg.contains("uq_name_change_pending_subject")) {
                throw error("MEMBER_NAME_SYNC_PENDING", HttpStatus.CONFLICT);
            }
            throw error("MEMBER_PHONE_DUPLICATED", HttpStatus.CONFLICT);
        }
    }

    private UpdateResult doUpdate(UpdateCommand cmd, String firstName, String lastName,
            String phone) {
        LockedMember member = lockMember(cmd.membershipId());
        if (cmd.postLockGuard() != null) {
            cmd.postLockGuard().accept(member);
        }
        if (member.version() != cmd.expectedVersion()) {
            throw error("MEMBER_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        boolean phoneChanged = !java.util.Objects.equals(member.phone(), phone);
        if (phoneChanged && phone != null) {
            Integer dup = jdbc.queryForObject("""
                    SELECT count(*) FROM membership_schema.membership
                    WHERE phone = ? AND membership_id <> ?
                    """, Integer.class, phone, member.membershipId());
            if (dup != null && dup > 0) {
                throw error("MEMBER_PHONE_DUPLICATED", HttpStatus.CONFLICT);
            }
        }
        OutboxRow latest = latestOutbox(member.subject());
        boolean nameMatchesCurrent = firstName.equals(member.firstName())
                && lastName.equals(member.lastName());
        boolean nameMatchesLatestTarget = latest != null
                && firstName.equals(latest.newFirstName())
                && lastName.equals(latest.newLastName());
        boolean needNameChange;
        if (latest != null && "PENDING".equals(latest.status())) {
            // Đang chờ đồng bộ: gửi lại đúng tên đích + SĐT không đổi là no-op;
            // mọi thay đổi khác bị chặn toàn bộ để không chồng yêu cầu.
            if (nameMatchesLatestTarget && !phoneChanged) {
                return new UpdateResult(member.membershipId(), member.version(),
                        "UNCHANGED", "PENDING", latest.seq());
            }
            throw error("MEMBER_NAME_SYNC_PENDING", HttpStatus.CONFLICT);
        } else if (latest != null && "FAILED".equals(latest.status())) {
            // Sửa đè bản FAILED kể cả khi gửi lại đúng tên đích.
            needNameChange = true;
        } else {
            needNameChange = !nameMatchesCurrent;
        }
        if (!phoneChanged && !needNameChange) {
            return new UpdateResult(member.membershipId(), member.version(),
                    "UNCHANGED", "UNCHANGED", latest == null ? null : latest.seq());
        }
        String correlationId = UUID.randomUUID().toString();
        UUID outboxId = null;
        Long seq = latest == null ? null : latest.seq();
        if (needNameChange) {
            if (latest != null && "FAILED".equals(latest.status())) {
                jdbc.update("""
                        UPDATE membership_schema.member_name_change_outbox
                        SET status = 'SUPERSEDED', claimed_at = NULL, claim_token = NULL,
                            updated_at = clock_timestamp()
                        WHERE outbox_id = ? AND status = 'FAILED'
                        """, latest.outboxId());
            }
            seq = (latest == null ? 0L : latest.seq()) + 1;
            outboxId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO membership_schema.member_name_change_outbox (
                        outbox_id, membership_id, subject, name_change_seq,
                        old_first_name, old_last_name, new_first_name, new_last_name,
                        status, attempt_count, next_attempt_at, actor_membership_id,
                        reason, correlation_id, actor_domain)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', 0, NULL, ?, ?, ?, ?)
                    """, outboxId, member.membershipId(), member.subject(), seq,
                    member.firstName(), member.lastName(), firstName, lastName,
                    cmd.actorMembershipId(), cmd.reason(), correlationId, cmd.actorDomain());
        }
        long newVersion = member.version();
        if (phoneChanged) {
            jdbc.update("""
                    UPDATE membership_schema.membership
                    SET phone = ?, updated_at = clock_timestamp(), version = version + 1
                    WHERE membership_id = ? AND version = ?
                    """, phone, member.membershipId(), member.version());
            newVersion = member.version() + 1;
        }
        if (phoneChanged && !member.membershipId().equals(cmd.actorMembershipId())) {
            // MB-05: mail SĐT enqueue cùng transaction; tự sửa không gửi mail.
            java.util.List<String[]> contact = jdbc.query("""
                    SELECT email, full_name FROM membership_schema.membership
                    WHERE membership_id = ?
                    """, (rs, row) -> new String[] {rs.getString(1), rs.getString(2)},
                    member.membershipId());
            String actorName = null;
            if (!"SYSTEM".equals(cmd.actorDomain())) {
                java.util.List<String> names = jdbc.query("""
                        SELECT full_name FROM membership_schema.membership
                        WHERE membership_id = ?
                        """, (rs, row) -> rs.getString(1), cmd.actorMembershipId());
                actorName = names.isEmpty() ? null : names.get(0);
            }
            if (!contact.isEmpty()) {
                MemberProfileMailQueue.enqueuePhone(jdbc, correlationId, member.membershipId(),
                        contact.get(0)[0], contact.get(0)[1],
                        MemberProfileMailQueue.actorDisplay(cmd.actorDomain(), actorName),
                        member.phone(), phone, cmd.reason());
            }
        }
        insertAudit(member.membershipId(), member.subject(), cmd.actorMembershipId(),
                cmd.actorDomain(), member.firstName(), firstName,
                member.lastName(), lastName, member.phone(), phone, cmd.reason(),
                needNameChange ? seq : null, needNameChange ? "PENDING" : null,
                correlationId, outboxId);
        return new UpdateResult(member.membershipId(), newVersion,
                phoneChanged ? "UPDATED" : "UNCHANGED",
                needNameChange ? "PENDING" : "UNCHANGED", seq);
    }


    /**
     * Thử đồng bộ lại bản FAILED mới nhất; expectedNameChangeSeq lệch thì
     * 409 để không retry nhầm bản mới hơn do admin khác vừa sửa đè.
     */
    public RetryResult retry(RetryCommand cmd) {
        if (cmd.expectedNameChangeSeq() == null) {
            throw error("MEMBER_NAME_SYNC_NOT_RETRYABLE", HttpStatus.BAD_REQUEST);
        }
        return transactions.execute(status -> {
            LockedMember member = lockMember(cmd.membershipId());
            if (cmd.postLockGuard() != null) {
                cmd.postLockGuard().accept(member);
            }
            OutboxRow latest = latestOutbox(member.subject());
            if (latest == null || !"FAILED".equals(latest.status())) {
                if (latest != null && "PENDING".equals(latest.status())) {
                    throw error("MEMBER_NAME_SYNC_PENDING", HttpStatus.CONFLICT);
                }
                throw error("MEMBER_NAME_SYNC_NOT_RETRYABLE", HttpStatus.CONFLICT);
            }
            if (latest.seq() != cmd.expectedNameChangeSeq()) {
                throw error("MEMBER_NAME_SYNC_NOT_RETRYABLE", HttpStatus.CONFLICT);
            }
            String correlationId = UUID.randomUUID().toString();
            int updated = jdbc.update("""
                    UPDATE membership_schema.member_name_change_outbox
                    SET status = 'PENDING', attempt_count = 0, next_attempt_at = NULL,
                        last_error = NULL, claimed_at = NULL, claim_token = NULL,
                        correlation_id = ?, updated_at = clock_timestamp()
                    WHERE outbox_id = ? AND status = 'FAILED' AND name_change_seq = ?
                    """, correlationId, latest.outboxId(), cmd.expectedNameChangeSeq());
            if (updated == 0) {
                throw error("MEMBER_NAME_SYNC_NOT_RETRYABLE", HttpStatus.CONFLICT);
            }
        insertAudit(member.membershipId(), member.subject(), cmd.actorMembershipId(),
                    cmd.actorDomain(), latest.newFirstName(), latest.newFirstName(),
                    latest.newLastName(), latest.newLastName(), member.phone(), member.phone(),
                    cmd.reason(), latest.seq(), "PENDING", correlationId, latest.outboxId());
            return new RetryResult(member.membershipId(), "PENDING", latest.seq(), 0);
        });
    }


    private LockedMember lockMember(String membershipId) {
        List<LockedMember> rows = jdbc.query("""
                SELECT membership_id, subject, first_name, last_name, phone, status, version
                FROM membership_schema.membership WHERE membership_id = ? FOR UPDATE
                """, (rs, row) -> new LockedMember(
                        rs.getString("membership_id"), rs.getString("subject"),
                        rs.getString("first_name"), rs.getString("last_name"),
                        rs.getString("phone"), rs.getString("status"), rs.getLong("version")),
                membershipId);
        if (rows.isEmpty()) {
            throw error("MEMBER_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return rows.get(0);
    }

    private OutboxRow latestOutbox(String subject) {
        List<OutboxRow> rows = jdbc.query("""
                SELECT outbox_id, name_change_seq, status, attempt_count, last_error,
                       updated_at, new_first_name, new_last_name
                FROM membership_schema.member_name_change_outbox
                WHERE subject = ? ORDER BY name_change_seq DESC LIMIT 1
                """, (rs, row) -> new OutboxRow(
                        rs.getObject("outbox_id", UUID.class), rs.getLong("name_change_seq"),
                        rs.getString("status"), rs.getInt("attempt_count"),
                        rs.getString("last_error"), instant(rs.getTimestamp("updated_at")),
                        rs.getString("new_first_name"), rs.getString("new_last_name")), subject);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void insertAudit(String membershipId, String subject, String actorMembershipId,
            String actorDomain, String beforeFirst, String afterFirst,
            String beforeLast, String afterLast, String beforePhone, String afterPhone,
            String reason, Long seq, String syncStatus, String correlationId, UUID outboxId) {
        jdbc.update("""
                INSERT INTO membership_schema.member_profile_audit (
                    audit_id, membership_id, subject, actor_membership_id, actor_domain,
                    action, before_first_name, after_first_name, before_last_name, after_last_name,
                    before_phone, after_phone, reason, name_change_seq, sync_status,
                    correlation_id, outbox_id)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, 'PROFILE_UPDATE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, membershipId, subject, actorMembershipId, actorDomain,
                beforeFirst, afterFirst, beforeLast, afterLast, beforePhone, afterPhone,
                reason, seq, syncStatus, correlationId, outboxId);
    }

    /** Chuẩn hóa SĐT đúng thứ tự MB-01; rỗng thành NULL (xóa trắng). */
    static String normalizePhone(String raw) {
        if (raw == null) {
            return null;
        }
        String stripped = raw.replaceAll("[\\s.\\-()]", "");
        if (stripped.startsWith("+840")) {
            stripped = "0" + stripped.substring(4);
        } else if (stripped.startsWith("+84")) {
            stripped = "0" + stripped.substring(3);
        }
        return stripped.isEmpty() ? null : stripped;
    }

    static String normalizeName(String raw) {
        if (raw == null) {
            return null;
        }
        String normalized = raw.trim().replaceAll("\\s+", " ");
        return normalized.isEmpty() ? null : normalized;
    }

    private static Instant instant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    static BusinessException error(String code, HttpStatus status) {
        return new BusinessException(code, status, code);
    }
}
