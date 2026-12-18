package com.posadvance.platform.membership.internal.repository.membership;

import com.posadvance.platform.common.exception.BusinessException;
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
                            status = CASE WHEN current_member.status = 'INACTIVE' AND ? THEN 'ACTIVE' ELSE current_member.status END,
                            updated_at = clock_timestamp(),
                            version = current_member.version + 1
                        WHERE (current_member.status = 'ACTIVE' OR (current_member.status = 'INACTIVE' AND ?))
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
                                CASE WHEN current_member.status = 'INACTIVE' AND ? THEN 'ACTIVE' ELSE current_member.status END
                          )
                        RETURNING membership_id
                        """,
                (row, rowNum) -> row.getString("membership_id"),
                UUID.randomUUID().toString(),
                subject, firstName, lastName, name, verifiedEmail,
                issued, issued, issued, issued, issued, issued,
                allowInactiveOwner, allowInactiveOwner,
                issued, issued, issued, issued, issued, issued,
                allowInactiveOwner);

        if (rows.size() == 1) {
            return rows.getFirst();
        }
        // Không có dòng update: hoặc no-op (JWT cũ bị chặn, không đổi gì) hoặc member INACTIVE.
        var existing = jdbc.query(
                """
                        SELECT membership_id FROM membership_schema.membership
                        WHERE subject = ?
                          AND (status = 'ACTIVE' OR (status = 'INACTIVE' AND ?))
                        """,
                (row, rowNum) -> row.getString("membership_id"),
                subject, allowInactiveOwner);
        if (existing.size() != 1) {
            throw new BusinessException("CANONICAL_MEMBERSHIP_INACTIVE", HttpStatus.CONFLICT);
        }
        return existing.getFirst();
    }

}
