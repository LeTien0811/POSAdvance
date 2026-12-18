package com.posadvance.platform.membership.internal.basicinfo;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.posadvance.platform.notification.api.MailContracts.Rendered;
import com.posadvance.platform.notification.api.MailDeliveryTransport;

/**
 * MB-05: gửi mail sửa hộ qua transport SMTP hiện có. Retry dài 5 lượt
 * 30s/2m/10m/30m/2h; lỗi gửi không rollback dữ liệu member. Gửi mơ hồ:
 * nếu transport ném lỗi sau khi có thể đã gửi, vẫn theo trần retry của
 * hàng đợi này và dedupe enqueue ngăn bản ghi trùng.
 * Bật bằng membership.profile-mail.enabled=true.
 */
@Component
@ConditionalOnProperty(name = "membership.profile-mail.enabled", havingValue = "true")
class MemberProfileMailWorker {

    private static final Logger log = LoggerFactory.getLogger(MemberProfileMailWorker.class);
    static final int MAX_ATTEMPTS = 5;
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final MailDeliveryTransport transport;

    MemberProfileMailWorker(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
            MailDeliveryTransport transport) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transport = transport;
    }

    record ClaimedMail(UUID mailId, String fieldKind, String recipientEmail, String memberName,
            String actorDisplay, String beforeValue, String afterValue, String reason,
            Instant createdAt, int attemptCount, UUID claimToken) {
    }

    static Duration delayForAttempt(int attemptNumber) {
        return switch (attemptNumber) {
            case 1 -> Duration.ofSeconds(30);
            case 2 -> Duration.ofMinutes(2);
            case 3 -> Duration.ofMinutes(10);
            case 4 -> Duration.ofMinutes(30);
            default -> Duration.ofHours(2);
        };
    }

    static Rendered render(ClaimedMail mail) {
        if ("ACCOUNT_STATUS".equals(mail.fieldKind())) {
            return renderAccountStatus(mail);
        }
        String fieldLabel = "PHONE".equals(mail.fieldKind()) ? "Số điện thoại" : "Họ tên";
        String subject = "Thông tin tài khoản của bạn vừa được cập nhật";
        String plain = """
                Xin chào %s,

                %s vừa cập nhật thông tin tài khoản của bạn lúc %s.

                %s: %s -> %s
                Lý do: %s

                Nếu đây không phải yêu cầu của bạn, vui lòng liên hệ quản lý hoặc quản trị hệ thống POSAdvance.
                """.formatted(mail.memberName(), mail.actorDisplay(),
                TIME_FORMAT.format(mail.createdAt()), fieldLabel,
                mail.beforeValue(), mail.afterValue(),
                mail.reason() == null ? "" : mail.reason());
        String html = "<p>" + escapeHtml(plain).replace("\n", "<br>") + "</p>";
        return new Rendered(subject, html, plain);
    }

    // Mail trạng thái tài khoản: không chứa lý do khóa/đình chỉ.
    private static Rendered renderAccountStatus(ClaimedMail mail) {
        String subject = "Trạng thái tài khoản POSAdvance của bạn vừa thay đổi";
        String plain = """
                Xin chào %s,

                %s vừa cập nhật trạng thái tài khoản của bạn lúc %s.

                Trạng thái: %s -> %s

                Nếu đây không phải yêu cầu của bạn, vui lòng liên hệ quản lý hoặc quản trị hệ thống POSAdvance.
                """.formatted(mail.memberName(), mail.actorDisplay(),
                TIME_FORMAT.format(mail.createdAt()), mail.beforeValue(), mail.afterValue());
        String html = "<p>" + escapeHtml(plain).replace("\n", "<br>") + "</p>";
        return new Rendered(subject, html, plain);
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Scheduled(fixedDelayString = "${membership.profile-mail.delay-ms:5000}")
    public void poll() {
        List<ClaimedMail> batch;
        try {
            batch = claimBatch(20);
        } catch (RuntimeException ex) {
            log.warn("member-profile mail claim failed: {}", ex.getClass().getSimpleName());
            return;
        }
        for (ClaimedMail mail : batch) {
            deliver(mail);
        }
    }

    private List<ClaimedMail> claimBatch(int limit) {
        return transactions.execute(status -> jdbc.query("""
                UPDATE membership_schema.member_profile_mail_queue AS q
                SET claimed_at = clock_timestamp(), claim_token = gen_random_uuid(),
                    updated_at = clock_timestamp()
                WHERE q.mail_id IN (
                    SELECT mail_id FROM membership_schema.member_profile_mail_queue
                    WHERE status = 'PENDING'
                      AND (next_attempt_at IS NULL OR next_attempt_at <= clock_timestamp())
                      AND (claimed_at IS NULL
                           OR claimed_at < clock_timestamp() - interval '2 minutes')
                    ORDER BY next_attempt_at NULLS FIRST, created_at
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED
                )
                RETURNING q.mail_id, q.field_kind, q.recipient_email, q.member_name,
                          q.actor_display, q.before_value, q.after_value, q.reason,
                          q.created_at, q.attempt_count, q.claim_token
                """,
                (rs, row) -> new ClaimedMail(
                        rs.getObject("mail_id", UUID.class),
                        rs.getString("field_kind"),
                        rs.getString("recipient_email"),
                        rs.getString("member_name"),
                        rs.getString("actor_display"),
                        rs.getString("before_value"),
                        rs.getString("after_value"),
                        rs.getString("reason"),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getInt("attempt_count"),
                        rs.getObject("claim_token", UUID.class)),
                limit));
    }

    private void deliver(ClaimedMail mail) {
        int attemptNumber = mail.attemptCount() + 1;
        try {
            transport.send(mail.recipientEmail(), render(mail));
            markOutcome(mail, true, null, attemptNumber);
        } catch (RuntimeException ex) {
            markOutcome(mail, false, ex.getClass().getSimpleName(), attemptNumber);
        }
    }

    private void markOutcome(ClaimedMail mail, boolean sent, String errorCode, int attemptNumber) {
        boolean exhausted = !sent && attemptNumber >= MAX_ATTEMPTS;
        transactions.executeWithoutResult(status -> jdbc.update("""
                UPDATE membership_schema.member_profile_mail_queue
                SET status = ?, attempt_count = attempt_count + 1, last_error = ?,
                    next_attempt_at = CASE WHEN ? OR ? THEN NULL
                        ELSE clock_timestamp() + make_interval(secs => ?) END,
                    claimed_at = NULL, claim_token = NULL,
                    updated_at = clock_timestamp()
                WHERE mail_id = ? AND status = 'PENDING' AND claim_token = ?
                """, sent ? "SENT" : exhausted ? "FAILED" : "PENDING",
                sent ? null : errorCode, sent, exhausted,
                delayForAttempt(attemptNumber).toSeconds(),
                mail.mailId(), mail.claimToken()));
        log.info("member-profile mail field={} result={} attempts={}",
                mail.fieldKind(), sent ? "SENT" : exhausted ? "FAILED" : "RETRY", attemptNumber);
    }
}
