package com.posadvance.platform.membership.internal.accountstatus;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.membership.internal.basicinfo.MemberProfileMailQueue;

import lombok.RequiredArgsConstructor;

/**
 * Lazy expiry đình chỉ: member SUSPENDED đã qua suspended_until được
 * chuyển ACTIVE ngay khi identity resolve / MemberContext chạm tới,
 * không phụ thuộc worker quét (commit 2). Chạy REQUIRES_NEW để commit
 * độc lập kể cả khi transaction gọi là read-only hoặc sau đó bị chặn.
 *
 * Tranh chấp worker vs gỡ thủ công vs đăng nhập: khóa dòng Membership
 * (FOR UPDATE) rồi kiểm tra lại trạng thái + mốc hạn dưới khóa; chỉ
 * người thắng ghi audit ACCOUNT_SUSPEND_EXPIRED và enqueue mail
 * ACCOUNT_STATUS đúng một lần (correlation theo version trước chuyển
 * đổi nên mỗi đợt đình chỉ một correlation, dedupe của hàng đợi mail
 * là chốt thứ hai). Mail không chứa lý do đình chỉ gốc.
 */
@Service
@RequiredArgsConstructor
public class SuspensionExpiryService {

    private final JdbcTemplate jdbc;

    private record LockedMember(String membershipId, String subject, String email, String fullName,
            String status, Instant suspendedUntil, long version) {
    }

    /** @return true nếu vừa chuyển SUSPENDED hết hạn về ACTIVE. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireSuspensionIfNeeded(String membershipId) {
        if (membershipId == null || membershipId.isBlank()) {
            return false;
        }
        return expireLocked(membershipId);
    }

    /** Bản theo subject cho identity resolve (chưa biết membershipId). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireSuspensionIfNeededBySubject(String subject) {
        if (subject == null || subject.isBlank()) {
            return false;
        }
        List<String> due = jdbc.query("""
                SELECT membership_id FROM membership_schema.membership
                WHERE subject = ? AND status = 'SUSPENDED'
                  AND suspended_until IS NOT NULL AND suspended_until <= clock_timestamp()
                """, (row, rowNum) -> row.getString("membership_id"), subject);
        return !due.isEmpty() && expireLocked(due.getFirst());
    }

    private boolean expireLocked(String membershipId) {
        List<LockedMember> rows = jdbc.query("""
                SELECT membership_id, subject, email, full_name, status, suspended_until, version
                FROM membership_schema.membership
                WHERE membership_id = ?
                FOR UPDATE
                """, (row, rowNum) -> new LockedMember(
                row.getString("membership_id"), row.getString("subject"), row.getString("email"),
                row.getString("full_name"), row.getString("status"),
                row.getObject("suspended_until", Timestamp.class) == null ? null
                        : row.getObject("suspended_until", Timestamp.class).toInstant(),
                row.getLong("version")), membershipId);
        if (rows.isEmpty()) {
            return false;
        }
        LockedMember member = rows.getFirst();
        Instant now = Instant.now();
        if (!"SUSPENDED".equals(member.status()) || member.suspendedUntil() == null
                || member.suspendedUntil().isAfter(now)) {
            return false;
        }

        int updated = jdbc.update("""
                UPDATE membership_schema.membership
                SET status = 'ACTIVE', suspended_until = NULL, status_origin = NULL,
                    status_reason = NULL, updated_at = clock_timestamp(), version = version + 1
                WHERE membership_id = ? AND status = 'SUSPENDED'
                  AND suspended_until IS NOT NULL AND suspended_until <= clock_timestamp()
                """, membershipId);
        if (updated != 1) {
            return false;
        }

        String correlationId = "account-status-expired:" + membershipId + ":" + member.version();
        // actor_membership_id NOT NULL: lấy người đình chỉ gốc từ audit gần
        // nhất; không có (dữ liệu cũ) thì ghi chính member, actor_domain
        // SYSTEM và reason hệ thống phân biệt đây là hết hạn tự động.
        List<String> originalActor = jdbc.query("""
                SELECT actor_membership_id FROM membership_schema.member_profile_audit
                WHERE membership_id = ? AND action = 'ACCOUNT_SUSPEND'
                ORDER BY created_at DESC LIMIT 1
                """, (row, rowNum) -> row.getString("actor_membership_id"), membershipId);
        String actorId = originalActor.isEmpty() ? membershipId : originalActor.getFirst();
        jdbc.update("""
                INSERT INTO membership_schema.member_profile_audit (
                    audit_id, membership_id, subject, actor_membership_id, actor_domain,
                    action, before_status, after_status,
                    before_suspended_until, after_suspended_until, reason, correlation_id)
                VALUES (?, ?, ?, ?, 'SYSTEM', 'ACCOUNT_SUSPEND_EXPIRED',
                        'SUSPENDED', 'ACTIVE', ?, NULL, ?, ?)
                """, UUID.randomUUID(), membershipId, member.subject(), actorId,
                Timestamp.from(member.suspendedUntil()),
                "Đình chỉ đã hết hạn", correlationId);

        MemberProfileMailQueue.enqueueAccountStatus(jdbc, correlationId, membershipId, member.email(),
                member.fullName(), MemberProfileMailQueue.actorDisplay("SYSTEM", null),
                "SUSPENDED", "ACTIVE");
        return true;
    }
}
