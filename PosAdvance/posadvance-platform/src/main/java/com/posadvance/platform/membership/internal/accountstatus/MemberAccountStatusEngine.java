package com.posadvance.platform.membership.internal.accountstatus;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.basicinfo.MemberProfileMailQueue;

/**
 * Engine kỹ thuật khóa/mở khóa/đình chỉ/gỡ đình chỉ tài khoản member
 * (commit 2/4), mẫu MemberBasicInfoEngine MB-03: khóa dòng Membership
 * trước, chạy postLockGuard của facade dưới khóa, kiểm tra
 * expectedVersion + máy trạng thái, rồi ghi trạng thái + audit + outbox
 * thu hồi phiên (event_type REVOKE) + mail ACCOUNT_STATUS trong cùng
 * một transaction. Engine không biết luật portal (quyền, scope actor,
 * bảo vệ SYSTEM_ADMIN) — facade truyền qua command + postLockGuard.
 *
 * Máy trạng thái (Owner 2026-12-19):
 * ACTIVE --lock--> INACTIVE/ADMIN_LOCK; INACTIVE/LIFECYCLE --lock-->
 * INACTIVE/ADMIN_LOCK (nâng mức, vẫn ghi audit); SUSPENDED --lock-->
 * INACTIVE/ADMIN_LOCK (xóa suspended_until); INACTIVE/ADMIN_LOCK
 * --unlock--> ACTIVE; ACTIVE --suspend--> SUSPENDED + suspended_until
 * (tương lai, tối đa 90 ngày); SUSPENDED --suspend--> gia hạn/đổi mốc;
 * SUSPENDED --unsuspend--> ACTIVE. Trùng trạng thái đích là no-op
 * UNCHANGED: không audit, không tăng version (lý do vẫn bắt buộc ở
 * facade). Chuyển đổi còn lại 409 MEMBER_STATUS_CONFLICT.
 */
@Component
public class MemberAccountStatusEngine {

    static final int MAX_REASON_LENGTH = 500;
    static final int STATUS_REASON_LENGTH = 64;
    static final Duration MAX_SUSPEND_DURATION = Duration.ofDays(90);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public MemberAccountStatusEngine(JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public enum Action {
        LOCK, UNLOCK, SUSPEND, UNSUSPEND
    }

    /** Ảnh chụp member sau khi khóa dòng, đưa cho postLockGuard kiểm tra. */
    public record LockedMember(String membershipId, String subject, String email,
            String fullName, String status, String statusOrigin, Instant suspendedUntil,
            String statusReason, long version) {
    }

    public record Command(String membershipId, Action action, String actorDomain,
            String actorMembershipId, String reason, Instant suspendedUntil,
            Long expectedVersion, Consumer<LockedMember> postLockGuard) {
    }

    /** outcome: UPDATED khi chuyển đổi thật, UNCHANGED khi no-op. */
    public record Result(String membershipId, String outcome, String status,
            String statusOrigin, Instant suspendedUntil, long version) {
    }

    /** Quyết định máy trạng thái thuần, tách để unit test không cần DB. */
    record Transition(boolean noop, String toStatus, String toOrigin,
            Instant toSuspendedUntil, String auditAction, boolean revokeSessions) {
    }

    public Result execute(Command cmd) {
        String reason = requireReason(cmd.reason());
        if (cmd.action() == Action.SUSPEND) {
            requireSuspendedUntil(cmd.suspendedUntil(), Instant.now());
        }
        if (cmd.expectedVersion() == null) {
            throw error("MEMBER_VERSION_CONFLICT", HttpStatus.BAD_REQUEST);
        }
        if (cmd.membershipId() != null
                && cmd.membershipId().equals(cmd.actorMembershipId())) {
            throw error("MEMBER_SELF_ACTION_DENIED", HttpStatus.FORBIDDEN);
        }
        return transactions.execute(status -> doExecute(cmd, reason));
    }

    private Result doExecute(Command cmd, String reason) {
        LockedMember member = lockMember(cmd.membershipId());
        if (cmd.postLockGuard() != null) {
            cmd.postLockGuard().accept(member);
        }
        if (member.version() != cmd.expectedVersion()) {
            throw error("MEMBER_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        Transition transition = decide(cmd.action(), member.status(), member.statusOrigin(),
                member.suspendedUntil(), cmd.suspendedUntil());
        if (transition.noop()) {
            return new Result(member.membershipId(), "UNCHANGED", member.status(),
                    member.statusOrigin(), member.suspendedUntil(), member.version());
        }

        String statusReason = transition.toStatus().equals("ACTIVE")
                ? null : truncateStatusReason(reason);
        int updated = jdbc.update("""
                UPDATE membership_schema.membership
                SET status = ?, status_origin = ?, suspended_until = ?,
                    status_reason = ?, updated_at = clock_timestamp(),
                    version = version + 1
                WHERE membership_id = ? AND version = ?
                """, transition.toStatus(), transition.toOrigin(),
                transition.toSuspendedUntil() == null ? null
                        : Timestamp.from(transition.toSuspendedUntil()),
                statusReason, member.membershipId(), member.version());
        if (updated != 1) {
            throw error("MEMBER_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }

        String correlationId = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO membership_schema.member_profile_audit (
                    audit_id, membership_id, subject, actor_membership_id, actor_domain,
                    action, before_status, after_status,
                    before_suspended_until, after_suspended_until, reason, correlation_id)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, member.membershipId(), member.subject(), cmd.actorMembershipId(),
                cmd.actorDomain(), transition.auditAction(), member.status(),
                transition.toStatus(),
                member.suspendedUntil() == null ? null
                        : Timestamp.from(member.suspendedUntil()),
                transition.toSuspendedUntil() == null ? null
                        : Timestamp.from(transition.toSuspendedUntil()),
                reason, correlationId);

        if (transition.revokeSessions()) {
            // Thu hồi phiên qua outbox dùng chung MB-05 (commit 3 xử lý
            // phía Gateway); Core vẫn chặn ở identity resolve ngay cả
            // khi thu hồi phiên chưa chạy xong.
            jdbc.update("""
                    INSERT INTO membership_schema.member_session_refresh_outbox (
                        refresh_id, subject, correlation_id, event_type)
                    VALUES (gen_random_uuid(), ?, ?, 'REVOKE')
                    ON CONFLICT (correlation_id) DO NOTHING
                    """, member.subject(), correlationId);
        }

        String actorName = null;
        if (!"SYSTEM".equals(cmd.actorDomain())) {
            List<String> names = jdbc.query("""
                    SELECT full_name FROM membership_schema.membership
                    WHERE membership_id = ?
                    """, (rs, row) -> rs.getString(1), cmd.actorMembershipId());
            actorName = names.isEmpty() ? null : names.get(0);
        }
        String afterValue = transition.toSuspendedUntil() == null
                ? transition.toStatus()
                : transition.toStatus() + " tới " + transition.toSuspendedUntil();
        // Mail không chứa nguyên văn lý do (Owner 2026-12-19); lý do đầy
        // đủ chỉ nằm trong audit.
        MemberProfileMailQueue.enqueueAccountStatus(jdbc, correlationId,
                member.membershipId(), member.email(), member.fullName(),
                MemberProfileMailQueue.actorDisplay(cmd.actorDomain(), actorName),
                member.status(), afterValue);

        return new Result(member.membershipId(), "UPDATED", transition.toStatus(),
                transition.toOrigin(), transition.toSuspendedUntil(),
                member.version() + 1);
    }

    private LockedMember lockMember(String membershipId) {
        List<LockedMember> rows = jdbc.query("""
                SELECT membership_id, subject, email, full_name, status, status_origin,
                       suspended_until, status_reason, version
                FROM membership_schema.membership WHERE membership_id = ? FOR UPDATE
                """, (rs, row) -> new LockedMember(
                        rs.getString("membership_id"), rs.getString("subject"),
                        rs.getString("email"), rs.getString("full_name"),
                        rs.getString("status"), rs.getString("status_origin"),
                        instant(rs.getTimestamp("suspended_until")),
                        rs.getString("status_reason"), rs.getLong("version")),
                membershipId);
        if (rows.isEmpty()) {
            throw error("MEMBER_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return rows.get(0);
    }

    /**
     * Máy trạng thái thuần. requestedUntil chỉ dùng cho SUSPEND và đã
     * qua requireSuspendedUntil. Ném 409 cho chuyển đổi không hợp lệ.
     */
    static Transition decide(Action action, String status, String statusOrigin,
            Instant currentUntil, Instant requestedUntil) {
        boolean adminLocked = AccountStatusGuard.isAdminLocked(status, statusOrigin);
        return switch (action) {
            case LOCK -> {
                if (adminLocked) {
                    yield noop(status, statusOrigin, currentUntil);
                }
                if ("ACTIVE".equals(status) || "SUSPENDED".equals(status)
                        || "INACTIVE".equals(status)) {
                    // INACTIVE ở đây là LIFECYCLE (ADMIN_LOCK đã no-op ở
                    // trên): nâng mức lên ADMIN_LOCK, ghi audit.
                    yield new Transition(false, "INACTIVE",
                            AccountStatusGuard.ORIGIN_ADMIN_LOCK, null,
                            "ACCOUNT_LOCK", true);
                }
                throw conflict();
            }
            case UNLOCK -> {
                if ("ACTIVE".equals(status)) {
                    yield noop(status, statusOrigin, currentUntil);
                }
                if (adminLocked) {
                    yield new Transition(false, "ACTIVE", null, null,
                            "ACCOUNT_UNLOCK", false);
                }
                // INACTIVE/LIFECYCLE không mở qua luồng này; SUSPENDED
                // phải gỡ đình chỉ.
                throw conflict();
            }
            case SUSPEND -> {
                if ("ACTIVE".equals(status)) {
                    yield new Transition(false, "SUSPENDED", null, requestedUntil,
                            "ACCOUNT_SUSPEND", true);
                }
                if ("SUSPENDED".equals(status)) {
                    if (requestedUntil != null && requestedUntil.equals(currentUntil)) {
                        yield noop(status, statusOrigin, currentUntil);
                    }
                    // Gia hạn/đổi mốc: phiên đã thu hồi từ lần đình chỉ
                    // đầu, không enqueue REVOKE lại.
                    yield new Transition(false, "SUSPENDED", null, requestedUntil,
                            "ACCOUNT_SUSPEND", false);
                }
                // INACTIVE: mở khóa trước rồi mới đình chỉ.
                throw conflict();
            }
            case UNSUSPEND -> {
                if ("ACTIVE".equals(status)) {
                    yield noop(status, statusOrigin, currentUntil);
                }
                if ("SUSPENDED".equals(status)) {
                    yield new Transition(false, "ACTIVE", null, null,
                            "ACCOUNT_UNSUSPEND", false);
                }
                throw conflict();
            }
        };
    }

    private static Transition noop(String status, String statusOrigin, Instant until) {
        return new Transition(true, status, statusOrigin, until, null, false);
    }

    private static BusinessException conflict() {
        return error("MEMBER_STATUS_CONFLICT", HttpStatus.CONFLICT);
    }

    /** Lý do bắt buộc mọi hành động: trim, 1..500 ký tự. */
    static String requireReason(String reason) {
        String trimmed = reason == null ? null : reason.trim();
        if (trimmed == null || trimmed.isEmpty() || trimmed.length() > MAX_REASON_LENGTH) {
            throw error("MEMBER_REASON_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    /** Mốc hết hạn đình chỉ: bắt buộc, ở tương lai, tối đa 90 ngày từ now. */
    static Instant requireSuspendedUntil(Instant suspendedUntil, Instant now) {
        if (suspendedUntil == null || !suspendedUntil.isAfter(now)
                || suspendedUntil.isAfter(now.plus(MAX_SUSPEND_DURATION))) {
            throw error("MEMBER_SUSPEND_UNTIL_INVALID", HttpStatus.BAD_REQUEST);
        }
        return suspendedUntil;
    }

    /** status_reason trên Membership chỉ giữ bản rút gọn để hiển thị nhanh. */
    static String truncateStatusReason(String reason) {
        return reason.length() <= STATUS_REASON_LENGTH
                ? reason : reason.substring(0, STATUS_REASON_LENGTH);
    }

    private static Instant instant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    static BusinessException error(String code, HttpStatus status) {
        return new BusinessException(code, status, code);
    }
}
