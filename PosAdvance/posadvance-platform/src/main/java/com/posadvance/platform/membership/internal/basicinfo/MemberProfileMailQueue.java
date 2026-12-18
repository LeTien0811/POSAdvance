package com.posadvance.platform.membership.internal.basicinfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * MB-05: enqueue mail sửa hộ cùng transaction nghiệp vụ, dedupe theo
 * (correlation_id, field_kind) để tách mail Tên/SĐT độc lập: tên FAILED
 * không làm mất mail SĐT. Email trống thì bỏ qua + log, không rollback.
 * SĐT chỉ lưu dạng đã che trong hàng đợi, không lưu số đầy đủ.
 */
public final class MemberProfileMailQueue {

    private static final Logger log = LoggerFactory.getLogger(MemberProfileMailQueue.class);

    private MemberProfileMailQueue() {
    }

    /** Che SĐT: 2 số đầu + 3 số cuối, dạng 09•• ••• 678. */
    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String digits = phone.trim();
        if (digits.length() < 5) {
            return "•••";
        }
        return digits.substring(0, 2) + "•• ••• " + digits.substring(digits.length() - 3);
    }

    public static String actorDisplay(String actorDomain, String actorName) {
        if ("SYSTEM".equals(actorDomain)) {
            // Ẩn tên cá nhân admin hệ thống trong mail (audit vẫn ghi đầy đủ).
            return "Quản trị viên hệ thống POSAdvance";
        }
        return actorName == null || actorName.isBlank() ? "Quản lý" : actorName;
    }

    public static void enqueuePhone(JdbcTemplate jdbc, String correlationId, String membershipId,
            String recipientEmail, String memberName, String actorDisplay,
            String beforePhone, String afterPhone, String reason) {
        enqueue(jdbc, correlationId, "PHONE", membershipId, recipientEmail, memberName,
                actorDisplay,
                beforePhone == null ? "Chưa có" : maskPhone(beforePhone),
                afterPhone == null ? "Đã gỡ bỏ" : maskPhone(afterPhone),
                reason);
    }

    public static void enqueueName(JdbcTemplate jdbc, String correlationId, String membershipId,
            String recipientEmail, String memberName, String actorDisplay,
            String beforeFullName, String afterFullName, String reason) {
        enqueue(jdbc, correlationId, "NAME", membershipId, recipientEmail, memberName,
                actorDisplay, beforeFullName, afterFullName, reason);
    }

    /**
     * Mail trạng thái tài khoản (khóa/mở khóa/đình chỉ/gỡ/hết hạn): chỉ ghi
     * trạng thái trước/sau, không bao giờ chứa lý do (lý do nằm trong audit).
     */
    public static void enqueueAccountStatus(JdbcTemplate jdbc, String correlationId, String membershipId,
            String recipientEmail, String memberName, String actorDisplay,
            String beforeStatus, String afterStatus) {
        enqueue(jdbc, correlationId, "ACCOUNT_STATUS", membershipId, recipientEmail, memberName,
                actorDisplay, beforeStatus, afterStatus, null);
    }

    private static void enqueue(JdbcTemplate jdbc, String correlationId, String fieldKind,
            String membershipId, String recipientEmail, String memberName, String actorDisplay,
            String beforeValue, String afterValue, String reason) {
        if (recipientEmail == null || recipientEmail.isBlank()) {
            log.warn("member-profile mail skipped: blank email membership={} field={} correlation={}",
                    membershipId, fieldKind, correlationId);
            return;
        }
        jdbc.update("""
                INSERT INTO membership_schema.member_profile_mail_queue (
                    mail_id, correlation_id, field_kind, membership_id, recipient_email,
                    member_name, actor_display, before_value, after_value, reason,
                    status, attempt_count, next_attempt_at)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', 0, NULL)
                ON CONFLICT (correlation_id, field_kind) DO NOTHING
                """, correlationId, fieldKind, membershipId, recipientEmail.trim(), memberName,
                actorDisplay, beforeValue, afterValue, reason);
    }
}
