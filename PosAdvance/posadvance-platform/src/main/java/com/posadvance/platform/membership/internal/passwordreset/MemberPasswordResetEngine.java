package com.posadvance.platform.membership.internal.passwordreset;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.passwordreset.KeycloakPasswordResetPort.Portal;

/**
 * Engine kỹ thuật đặt lại mật khẩu member (commit 2/3), dùng lại được
 * cho facade System hôm nay và Merchant sau này: facade truyền luật
 * portal qua command + postLockGuard, engine giữ cơ chế chống spam và
 * ghi vết. Reset không sửa dữ liệu Membership (không tăng version,
 * không cần expectedVersion).
 *
 * <p>Hai transaction ngắn kẹp một lần gọi Keycloak ngoài transaction:
 * <ol>
 *   <li>TX1 khóa dòng Membership (404 nếu không có), chạy postLockGuard
 *       dưới khóa, chỉ cho đích ACTIVE (khác 409), upsert + khóa dòng
 *       {@code member_password_reset_state}, kiểm tra claim đang giữ /
 *       cooldown 5 phút/member / trần 5 lần/24h/member / trần
 *       20 lần/1h/actor rồi đặt claim 30 giây và commit. Đếm chỉ gồm
 *       audit {@code PASSWORD_RESET_REQUESTED}, audit
 *       {@code PASSWORD_RESET_FAILED} mơ hồ (mail có thể đã gửi) và
 *       claim đang hoạt động; lần thất bại chắc chắn chưa gửi không
 *       tính. Vượt bất kỳ mốc nào đều 429
 *       {@code PASSWORD_RESET_COOLDOWN} kèm retryAt.</li>
 *   <li>Gọi {@link KeycloakPasswordResetPort} ngoài transaction để
 *       không giữ khóa DB trong lúc chờ mạng.</li>
 *   <li>TX2 thành công: audit {@code PASSWORD_RESET_REQUESTED} (actor,
 *       actor_domain, lý do, correlation, email đã che — không raw)
 *       + enqueue outbox REVOKE phiên MB-05 + cập nhật
 *       {@code last_requested_at} và nhả claim, cùng một transaction.
 *       Thất bại chắc chắn: audit {@code PASSWORD_RESET_FAILED} và
 *       nhả claim. Thất bại mơ hồ (timeout sau execute-actions): audit
 *       FAILED ambiguous và giữ claim thêm 120 giây để không gửi
 *       trùng khi mail có thể đã đi.</li>
 * </ol>
 * Keycloak đã trả 2xx mà TX2 lỗi DB: log ERROR kèm correlation/actor/
 * membership/subject (không email raw/token), giữ claim (kéo dài
 * best-effort) và trả 503 — không báo thành công giả khi chưa ghi vết.
 */
@Component
public class MemberPasswordResetEngine {

    private static final Logger log = LoggerFactory.getLogger(MemberPasswordResetEngine.class);

    static final int MAX_REASON_LENGTH = 500;
    static final Duration COOLDOWN = Duration.ofMinutes(5);
    static final int MEMBER_CAP = 5;
    static final Duration MEMBER_CAP_WINDOW = Duration.ofHours(24);
    static final int ACTOR_CAP = 20;
    static final Duration ACTOR_CAP_WINDOW = Duration.ofHours(1);
    static final Duration CLAIM_DURATION = Duration.ofSeconds(30);
    static final Duration AMBIGUOUS_CLAIM_DURATION = Duration.ofSeconds(120);

    /** Điều kiện đếm: đã gửi thật, hoặc mơ hồ có thể đã gửi. */
    private static final String COUNTED_AUDIT = """
            (action = 'PASSWORD_RESET_REQUESTED'
             OR (action = 'PASSWORD_RESET_FAILED' AND ambiguous))
            """;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final KeycloakPasswordResetPort port;
    private final Clock clock;

    @Autowired
    public MemberPasswordResetEngine(JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            KeycloakPasswordResetPort port) {
        this(jdbc, transactionManager, port, Clock.systemUTC());
    }

    MemberPasswordResetEngine(JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            KeycloakPasswordResetPort port, Clock clock) {
        this.jdbc = jdbc;
        this.transactions = transactionManager == null ? null
                : new TransactionTemplate(transactionManager);
        this.port = port;
        this.clock = clock;
    }

    /** Ảnh chụp member sau khi khóa dòng, đưa cho postLockGuard kiểm tra. */
    public record LockedMember(String membershipId, String subject, String email,
            String status) {
    }

    public record Command(String membershipId, String actorDomain,
            String actorMembershipId, String reason, Portal portal,
            Consumer<LockedMember> postLockGuard) {
    }

    public record Result(String status, String maskedEmail, Instant requestedAt) {
    }

    /** Claim đã commit ở TX1, mang theo sang lần gọi Keycloak + TX2. */
    private record Claim(LockedMember member, String correlationId) {
    }

    /**
     * Lỗi kèm mốc được thử lại: controller đặt header Retry-After từ
     * {@link #retryAfterSeconds()} và details retryAt ISO-8601 UTC.
     * Dùng cho 429 cooldown/trần và 503 khi Keycloak trả 429.
     */
    public static class PasswordResetRetryException extends BusinessException {
        private final Instant retryAt;
        private final long retryAfterSeconds;

        public PasswordResetRetryException(String code, HttpStatus status,
                Instant retryAt, Instant now) {
            super(code, status, code, Map.of(
                    "retryAt", retryAt.toString(),
                    "retryAfterSeconds", Math.max(1L,
                            Duration.between(now, retryAt).getSeconds())));
            this.retryAt = retryAt;
            this.retryAfterSeconds = Math.max(1L,
                    Duration.between(now, retryAt).getSeconds());
        }

        public Instant retryAt() {
            return retryAt;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    public Result execute(Command cmd) {
        String reason = requireReason(cmd.reason());
        if (cmd.membershipId() != null
                && cmd.membershipId().equals(cmd.actorMembershipId())) {
            throw error("MEMBER_SELF_ACTION_DENIED", HttpStatus.FORBIDDEN);
        }
        Claim claim = transactions.execute(status -> claim(cmd, reason));
        KeycloakPasswordResetPort.Result sent;
        try {
            sent = port.requestPasswordReset(claim.member().subject(),
                    claim.member().email(), cmd.portal());
        } catch (PasswordResetDispatchException ex) {
            recordFailure(cmd, reason, claim, ex);
            throw mapDispatch(ex, clock.instant());
        }
        return recordSuccess(cmd, reason, claim, sent);
    }

    // TX1: khóa Membership -> guard -> ACTIVE -> khóa state -> chống
    // spam -> đặt claim. Mọi kiểm tra đọc/ghi dưới hai khóa dòng này nên
    // hai admin bấm cùng lúc chỉ một người lấy được claim.
    private Claim claim(Command cmd, String reason) {
        LockedMember member = lockMember(cmd.membershipId());
        if (cmd.postLockGuard() != null) {
            cmd.postLockGuard().accept(member);
        }
        if (!"ACTIVE".equals(member.status())) {
            throw new BusinessException("MEMBER_STATUS_CONFLICT", HttpStatus.CONFLICT,
                    "MEMBER_STATUS_CONFLICT", Map.of("status", String.valueOf(member.status())));
        }
        jdbc.update("""
                INSERT INTO membership_schema.member_password_reset_state (membership_id)
                VALUES (?) ON CONFLICT (membership_id) DO NOTHING
                """, member.membershipId());
        List<Object[]> states = jdbc.query("""
                SELECT claimed_until, last_requested_at
                FROM membership_schema.member_password_reset_state
                WHERE membership_id = ? FOR UPDATE
                """, (rs, row) -> new Object[] {
                        instant(rs.getTimestamp(1)), instant(rs.getTimestamp(2)) },
                member.membershipId());
        Instant claimedUntil = (Instant) states.get(0)[0];
        Instant lastRequestedAt = (Instant) states.get(0)[1];

        Instant now = clock.instant();
        if (claimedUntil != null && claimedUntil.isAfter(now)) {
            throw cooldown(claimedUntil, now);
        }

        List<Instant> memberEvents = countedEvents("""
                SELECT created_at FROM membership_schema.member_profile_audit
                WHERE membership_id = ? AND %s AND created_at > ?
                ORDER BY created_at DESC LIMIT ?
                """.formatted(COUNTED_AUDIT),
                member.membershipId(), now.minus(MEMBER_CAP_WINDOW), MEMBER_CAP);
        Instant latest = memberEvents.isEmpty() ? null : memberEvents.get(0);
        if (lastRequestedAt != null && (latest == null || lastRequestedAt.isAfter(latest))) {
            latest = lastRequestedAt;
        }
        Instant cooldownRetry = cooldownRetryAt(latest, now);
        if (cooldownRetry != null) {
            throw cooldown(cooldownRetry, now);
        }
        Instant memberCapRetry = capRetryAt(memberEvents, MEMBER_CAP,
                MEMBER_CAP_WINDOW, now);
        if (memberCapRetry != null) {
            throw cooldown(memberCapRetry, now);
        }

        List<Instant> actorEvents = countedEvents("""
                SELECT created_at FROM membership_schema.member_profile_audit
                WHERE actor_membership_id = ? AND actor_domain = ? AND %s
                  AND created_at > ?
                ORDER BY created_at DESC LIMIT ?
                """.formatted(COUNTED_AUDIT),
                cmd.actorMembershipId(), cmd.actorDomain(),
                now.minus(ACTOR_CAP_WINDOW), ACTOR_CAP);
        // Claim đang hoạt động của actor trên member khác cũng chiếm một
        // suất trần actor: mail của claim đó có thể sắp/đã được gửi.
        List<Instant> actorClaims = jdbc.query("""
                SELECT claimed_until
                FROM membership_schema.member_password_reset_state
                WHERE claimed_by_membership_id = ? AND claimed_until > ?
                  AND membership_id <> ?
                ORDER BY claimed_until ASC
                """, (rs, row) -> instant(rs.getTimestamp(1)),
                cmd.actorMembershipId(), Timestamp.from(now), member.membershipId());
        Instant actorCapRetry = actorCapRetryAt(actorEvents, actorClaims, now);
        if (actorCapRetry != null) {
            throw cooldown(actorCapRetry, now);
        }

        String correlationId = UUID.randomUUID().toString();
        jdbc.update("""
                UPDATE membership_schema.member_password_reset_state
                SET claimed_until = ?, claimed_by_membership_id = ?,
                    claim_correlation_id = ?
                WHERE membership_id = ?
                """, Timestamp.from(now.plus(CLAIM_DURATION)),
                cmd.actorMembershipId(), correlationId, member.membershipId());
        return new Claim(member, correlationId);
    }

    // TX2 thành công. Khóa Membership trước state, cùng thứ tự TX1.
    private Result recordSuccess(Command cmd, String reason, Claim claim,
            KeycloakPasswordResetPort.Result sent) {
        Instant now = clock.instant();
        try {
            return transactions.execute(status -> {
                lockMemberRow(claim.member().membershipId());
                lockStateRow(claim.member().membershipId());
                insertAudit(cmd, claim, "PASSWORD_RESET_REQUESTED", reason,
                        sent.maskedEmail(), null, false);
                jdbc.update("""
                        INSERT INTO membership_schema.member_session_refresh_outbox (
                            refresh_id, subject, correlation_id, event_type)
                        VALUES (gen_random_uuid(), ?, ?, 'REVOKE')
                        ON CONFLICT (correlation_id) DO NOTHING
                        """, claim.member().subject(), claim.correlationId());
                jdbc.update("""
                        UPDATE membership_schema.member_password_reset_state
                        SET last_requested_at = ?, claimed_until = NULL,
                            claimed_by_membership_id = NULL,
                            claim_correlation_id = NULL
                        WHERE membership_id = ? AND claim_correlation_id = ?
                        """, Timestamp.from(now), claim.member().membershipId(),
                        claim.correlationId());
                return new Result("RESET_EMAIL_SENT", sent.maskedEmail(), now);
            });
        } catch (RuntimeException ex) {
            // Mail đã gửi (Keycloak 2xx) nhưng chưa ghi được audit/REVOKE:
            // giữ claim để không ai gửi trùng ngay, log đủ khóa truy vết
            // nhưng không email raw/token.
            log.error("password-reset audit failed after Keycloak 2xx "
                    + "correlationId={} actorMembershipId={} actorDomain={} "
                    + "membershipId={} subject={} errorType={}",
                    claim.correlationId(), cmd.actorMembershipId(), cmd.actorDomain(),
                    claim.member().membershipId(), claim.member().subject(),
                    ex.getClass().getSimpleName());
            extendClaimQuietly(claim);
            throw error("PASSWORD_RESET_AUDIT_FAILED", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    // TX2 thất bại: audit FAILED + nhả claim (chắc chắn chưa gửi) hoặc
    // giữ claim 120 giây (mơ hồ). Lỗi DB ở bước này không che lỗi gốc
    // trả cho admin; claim TX1 vẫn còn hạn nên không gửi trùng ngay.
    private void recordFailure(Command cmd, String reason, Claim claim,
            PasswordResetDispatchException failure) {
        Instant now = clock.instant();
        try {
            transactions.executeWithoutResult(status -> {
                lockMemberRow(claim.member().membershipId());
                lockStateRow(claim.member().membershipId());
                insertAudit(cmd, claim, "PASSWORD_RESET_FAILED", reason, null,
                        failure.errorCode(), failure.ambiguous());
                if (failure.ambiguous()) {
                    jdbc.update("""
                            UPDATE membership_schema.member_password_reset_state
                            SET claimed_until = ?
                            WHERE membership_id = ? AND claim_correlation_id = ?
                            """, Timestamp.from(now.plus(AMBIGUOUS_CLAIM_DURATION)),
                            claim.member().membershipId(), claim.correlationId());
                } else {
                    jdbc.update("""
                            UPDATE membership_schema.member_password_reset_state
                            SET claimed_until = NULL, claimed_by_membership_id = NULL,
                                claim_correlation_id = NULL
                            WHERE membership_id = ? AND claim_correlation_id = ?
                            """, claim.member().membershipId(),
                            claim.correlationId());
                }
            });
        } catch (RuntimeException ex) {
            log.error("password-reset failure audit failed "
                    + "correlationId={} actorMembershipId={} actorDomain={} "
                    + "membershipId={} subject={} errorCode={} ambiguous={} "
                    + "errorType={}",
                    claim.correlationId(), cmd.actorMembershipId(), cmd.actorDomain(),
                    claim.member().membershipId(), claim.member().subject(),
                    failure.errorCode(), failure.ambiguous(),
                    ex.getClass().getSimpleName());
        }
    }

    private void extendClaimQuietly(Claim claim) {
        try {
            transactions.executeWithoutResult(status -> jdbc.update("""
                    UPDATE membership_schema.member_password_reset_state
                    SET claimed_until = ?
                    WHERE membership_id = ? AND claim_correlation_id = ?
                    """, Timestamp.from(clock.instant().plus(AMBIGUOUS_CLAIM_DURATION)),
                    claim.member().membershipId(), claim.correlationId()));
        } catch (RuntimeException ex) {
            log.error("password-reset claim extension failed correlationId={} "
                    + "membershipId={} errorType={}",
                    claim.correlationId(), claim.member().membershipId(),
                    ex.getClass().getSimpleName());
        }
    }

    private void insertAudit(Command cmd, Claim claim, String action, String reason,
            String maskedEmail, String errorCode, boolean ambiguous) {
        jdbc.update("""
                INSERT INTO membership_schema.member_profile_audit (
                    audit_id, membership_id, subject, actor_membership_id,
                    actor_domain, action, reason, correlation_id,
                    masked_email, error_code, ambiguous)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, claim.member().membershipId(), claim.member().subject(),
                cmd.actorMembershipId(), cmd.actorDomain(), action, reason,
                claim.correlationId(), maskedEmail, errorCode, ambiguous);
    }

    private LockedMember lockMember(String membershipId) {
        List<LockedMember> rows = jdbc.query("""
                SELECT membership_id, subject, email, status
                FROM membership_schema.membership WHERE membership_id = ? FOR UPDATE
                """, (rs, row) -> new LockedMember(
                        rs.getString("membership_id"), rs.getString("subject"),
                        rs.getString("email"), rs.getString("status")),
                membershipId);
        if (rows.isEmpty()) {
            throw error("MEMBER_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return rows.get(0);
    }

    private void lockMemberRow(String membershipId) {
        jdbc.query("""
                SELECT membership_id FROM membership_schema.membership
                WHERE membership_id = ? FOR UPDATE
                """, (rs, row) -> rs.getString(1), membershipId);
    }

    private void lockStateRow(String membershipId) {
        jdbc.query("""
                SELECT membership_id
                FROM membership_schema.member_password_reset_state
                WHERE membership_id = ? FOR UPDATE
                """, (rs, row) -> rs.getString(1), membershipId);
    }

    private List<Instant> countedEvents(String sql, Object... args) {
        Object[] bound = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            bound[i] = args[i] instanceof Instant instant
                    ? Timestamp.from(instant) : args[i];
        }
        return jdbc.query(sql, (rs, row) -> instant(rs.getTimestamp(1)), bound);
    }

    private static PasswordResetRetryException cooldown(Instant retryAt, Instant now) {
        return new PasswordResetRetryException("PASSWORD_RESET_COOLDOWN",
                HttpStatus.TOO_MANY_REQUESTS, retryAt, now);
    }

    /** Mốc hết cooldown từ lần gửi (hoặc mơ hồ) gần nhất; null nếu đã qua. */
    static Instant cooldownRetryAt(Instant latest, Instant now) {
        if (latest == null) {
            return null;
        }
        Instant retryAt = latest.plus(COOLDOWN);
        return retryAt.isAfter(now) ? retryAt : null;
    }

    /**
     * Trần theo cửa sổ trượt: eventsDesc là các lần được đếm gần nhất
     * trước, tối đa cap phần tử. Đủ cap thì suất trống lại khi lần cũ
     * nhất trong nhóm rời cửa sổ.
     */
    static Instant capRetryAt(List<Instant> eventsDesc, int cap, Duration window,
            Instant now) {
        if (eventsDesc.size() < cap) {
            return null;
        }
        Instant retryAt = eventsDesc.get(cap - 1).plus(window);
        return retryAt.isAfter(now) ? retryAt : null;
    }

    /**
     * Trần actor gồm audit được đếm + claim đang hoạt động của actor.
     * Suất trống lại ở mốc sớm nhất trong: lần đếm thứ cap rời cửa sổ
     * 1h, hoặc claim sớm nhất hết hạn (nếu claim là phần đẩy vượt trần).
     */
    static Instant actorCapRetryAt(List<Instant> eventsDesc,
            List<Instant> activeClaimUntilAsc, Instant now) {
        int total = eventsDesc.size() + activeClaimUntilAsc.size();
        if (total < ACTOR_CAP) {
            return null;
        }
        // Mỗi audit được đếm trống suất khi rời cửa sổ 1h, mỗi claim
        // trống suất khi hết hạn; cần total - cap + 1 suất trống mới
        // được gửi tiếp.
        List<Instant> freeing = new ArrayList<>();
        for (Instant event : eventsDesc) {
            freeing.add(event.plus(ACTOR_CAP_WINDOW));
        }
        freeing.addAll(activeClaimUntilAsc);
        freeing.sort(Instant::compareTo);
        Instant retryAt = freeing.get(total - ACTOR_CAP);
        return retryAt.isAfter(now) ? retryAt : null;
    }

    /**
     * Ánh xạ lỗi dispatch sang HTTP cho admin: dữ liệu đích không gửi
     * được (thiếu email, không có user Keycloak, user disabled) là 409;
     * credential admin/Keycloak 429/cấu hình là 503 (thử lại sau, kèm
     * Retry-After nếu Keycloak cho); còn lại phía Keycloak/SMTP/redirect
     * 400/mơ hồ là 502.
     */
    static BusinessException mapDispatch(PasswordResetDispatchException ex, Instant now) {
        String code = ex.errorCode();
        Map<String, Object> details = Map.of(
                "errorCode", code, "ambiguous", ex.ambiguous());
        return switch (code) {
            case "MEMBER_EMAIL_MISSING", "KEYCLOAK_USER_NOT_FOUND",
                    "KEYCLOAK_USER_DISABLED" ->
                new BusinessException(code, HttpStatus.CONFLICT, code, details);
            case "KEYCLOAK_HTTP_429" -> new PasswordResetRetryException(code,
                    HttpStatus.SERVICE_UNAVAILABLE,
                    now.plusSeconds(ex.retryAfterSeconds() == null
                            ? 60L : Math.max(1L, ex.retryAfterSeconds())), now);
            default -> {
                if (ex.authFailure() || code.startsWith("PASSWORD_RESET_")) {
                    yield new BusinessException(code,
                            HttpStatus.SERVICE_UNAVAILABLE, code, details);
                }
                yield new BusinessException(code, HttpStatus.BAD_GATEWAY, code, details);
            }
        };
    }

    /** Lý do bắt buộc mọi lần reset: trim, 1..500 ký tự. */
    static String requireReason(String reason) {
        String trimmed = reason == null ? null : reason.trim();
        if (trimmed == null || trimmed.isEmpty() || trimmed.length() > MAX_REASON_LENGTH) {
            throw error("MEMBER_REASON_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private static Instant instant(Timestamp ts) {
        return ts == null ? null : ts.toInstant();
    }

    static BusinessException error(String code, HttpStatus status) {
        return new BusinessException(code, status, code);
    }
}
