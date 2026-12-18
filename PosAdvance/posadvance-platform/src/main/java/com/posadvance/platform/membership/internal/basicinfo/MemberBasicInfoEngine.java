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
                       phone, status, version, name_synced_at
                FROM membership_schema.membership WHERE membership_id = ?
                """, (rs, row) -> new MemberDetail(
                        rs.getString("membership_id"), rs.getString("subject"),
                        rs.getString("first_name"), rs.getString("last_name"),
                        rs.getString("full_name"), rs.getString("email"),
                        rs.getString("phone"), rs.getString("status"),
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
                base.version(), base.nameSyncedAt(), sync);
    }

    // MB03-NEXT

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
