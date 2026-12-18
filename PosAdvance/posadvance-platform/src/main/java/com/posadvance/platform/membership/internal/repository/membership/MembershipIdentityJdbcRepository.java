package com.posadvance.platform.membership.internal.repository.membership;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.accountstatus.AccountStatusGuard;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class MembershipIdentityJdbcRepository {
    private final JdbcTemplate jdbc;

    public String upsertVerifiedIdentity(String subject, String firstName, String lastName, String name,
            String verifiedEmail) {
        return upsertVerifiedIdentity(subject, firstName, lastName, name, verifiedEmail, false, null);
    }

    public String upsertVerifiedIdentity(String subject, String firstName, String lastName, String name,
            String verifiedEmail, boolean allowInactiveOwner) {
        return upsertVerifiedIdentity(subject, firstName, lastName, name, verifiedEmail, allowInactiveOwner, null);
    }

    public String upsertVerifiedIdentity(String subject, String firstName, String lastName, String name,
            String verifiedEmail, boolean allowInactiveOwner, Instant issuedAt) {
        // Insert member mới nếu chưa có subject; đã có thì update có chốt chặn JWT cũ:
        // chỉ ghi đè tên khi name_synced_at NULL hoặc iat (độ phân giải giây) mới hơn mốc đồng bộ.
        // WHERE ... IS DISTINCT FROM: JWT cũ bị chặn + email không đổi thì không ghi, không tăng version.
        Timestamp issued = issuedAt == null ? null : Timestamp.from(issuedAt);
        var rows = jdbc.query(
                """
                        INSERT INTO membership_schema.membership AS current_member
                            (membership_id, subject, first_name, last_name, full_name, email, status, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', clock_timestamp())
                        ON CONFLICT (subject) DO UPDATE SET
                            first_name = CASE WHEN current_member.name_synced_at IS NULL
                                    OR (?::timestamptz IS NOT NULL
                                        AND ?::timestamptz > date_trunc('second', current_member.name_synced_at))
                                THEN coalesce(excluded.first_name, current_member.first_name)
                                ELSE current_member.first_name END,
                            last_name = CASE WHEN current_member.name_synced_at IS NULL
                                    OR (?::timestamptz IS NOT NULL
                                        AND ?::timestamptz > date_trunc('second', current_member.name_synced_at))
                                THEN coalesce(excluded.last_name, current_member.last_name)
                                ELSE current_member.last_name END,
                            full_name = CASE WHEN current_member.name_synced_at IS NULL
                                    OR (?::timestamptz IS NOT NULL
                                        AND ?::timestamptz > date_trunc('second', current_member.name_synced_at))
                                THEN coalesce(excluded.full_name, current_member.full_name)
                                ELSE current_member.full_name END,
                            email = coalesce(excluded.email, current_member.email),
                            status = CASE WHEN current_member.status = 'INACTIVE' AND ?
                                    AND current_member.status_origin IS DISTINCT FROM 'ADMIN_LOCK'
                                THEN 'ACTIVE' ELSE current_member.status END,
                            status_origin = CASE WHEN current_member.status = 'INACTIVE' AND ?
                                    AND current_member.status_origin IS DISTINCT FROM 'ADMIN_LOCK'
                                THEN NULL ELSE current_member.status_origin END,
                            updated_at = clock_timestamp(),
                            version = current_member.version + 1
                        WHERE (current_member.status = 'ACTIVE' OR (current_member.status = 'INACTIVE' AND ?
                            AND current_member.status_origin IS DISTINCT FROM 'ADMIN_LOCK'))
                          AND (
                            current_member.first_name IS DISTINCT FROM CASE WHEN current_member.name_synced_at IS NULL
                                    OR (?::timestamptz IS NOT NULL
                                        AND ?::timestamptz > date_trunc('second', current_member.name_synced_at))
                                THEN coalesce(excluded.first_name, current_member.first_name)
                                ELSE current_member.first_name END
                            OR current_member.last_name IS DISTINCT FROM CASE WHEN current_member.name_synced_at IS NULL
                                    OR (?::timestamptz IS NOT NULL
                                        AND ?::timestamptz > date_trunc('second', current_member.name_synced_at))
                                THEN coalesce(excluded.last_name, current_member.last_name)
                                ELSE current_member.last_name END
                            OR current_member.full_name IS DISTINCT FROM CASE WHEN current_member.name_synced_at IS NULL
                                    OR (?::timestamptz IS NOT NULL
                                        AND ?::timestamptz > date_trunc('second', current_member.name_synced_at))
                                THEN coalesce(excluded.full_name, current_member.full_name)
                                ELSE current_member.full_name END
                            OR current_member.email IS DISTINCT FROM coalesce(excluded.email, current_member.email)
                            OR current_member.status IS DISTINCT FROM
                                CASE WHEN current_member.status = 'INACTIVE' AND ?
                                        AND current_member.status_origin IS DISTINCT FROM 'ADMIN_LOCK'
                                    THEN 'ACTIVE' ELSE current_member.status END
                          )
                        RETURNING membership_id
                        """,
                (row, rowNum) -> row.getString("membership_id"),
                UUID.randomUUID().toString(),
                subject, firstName, lastName, name, verifiedEmail,
                issued, issued, issued, issued, issued, issued,
                allowInactiveOwner, allowInactiveOwner, allowInactiveOwner,
                issued, issued, issued, issued, issued, issued,
                allowInactiveOwner);

        if (rows.size() == 1) {
            return rows.getFirst();
        }
        // Không có dòng update: hoặc no-op (JWT cũ bị chặn, không đổi gì) hoặc
        // member đang INACTIVE/SUSPENDED. Khóa admin và đình chỉ trả mã lỗi
        // riêng; INACTIVE vòng đời giữ mã cũ. allowInactiveOwner không bao
        // giờ tự mở khóa ADMIN_LOCK hay đình chỉ.
        var existing = jdbc.query(
                """
                        SELECT membership_id, status, status_origin, suspended_until
                        FROM membership_schema.membership
                        WHERE subject = ?
                        """,
                (row, rowNum) -> new Object[] {row.getString("membership_id"), row.getString("status"),
                        row.getString("status_origin"),
                        row.getObject("suspended_until", Timestamp.class)},
                subject);
        if (existing.size() != 1) {
            throw new BusinessException("CANONICAL_MEMBERSHIP_INACTIVE", HttpStatus.CONFLICT);
        }
        Object[] member = existing.getFirst();
        String status = (String) member[1];
        if ("ACTIVE".equals(status) || ("INACTIVE".equals(status) && allowInactiveOwner
                && !AccountStatusGuard.isAdminLocked(status, (String) member[2]))) {
            return (String) member[0];
        }
        if (AccountStatusGuard.isAdminLocked(status, (String) member[2])) {
            throw AccountStatusGuard.accountLocked();
        }
        if ("SUSPENDED".equals(status)) {
            Timestamp until = (Timestamp) member[3];
            throw AccountStatusGuard.accountSuspended(until == null ? null : until.toInstant());
        }
        throw new BusinessException("CANONICAL_MEMBERSHIP_INACTIVE", HttpStatus.CONFLICT);
    }

}
