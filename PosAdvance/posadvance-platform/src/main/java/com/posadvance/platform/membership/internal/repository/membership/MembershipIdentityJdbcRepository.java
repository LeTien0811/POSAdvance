package com.posadvance.platform.membership.internal.repository.membership;

import com.posadvance.platform.common.exception.BusinessException;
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
        return upsertVerifiedIdentity(subject, firstName, lastName, name, verifiedEmail, false);
    }

    public String upsertVerifiedIdentity(String subject, String firstName, String lastName, String name,
            String verifiedEmail, boolean allowInactiveOwner) {
        // Sẽ insert 1 member mới nếu chưa tồn tại bảng ghi nào với subject(keycloak
        // UUID) nếu đã tồn tại sẽ update với thông tin mới và tăng version bảng ghi
        var rows = jdbc.query(
                """
                        INSERT INTO membership_schema.membership AS current_member
                            (membership_id, subject, first_name, last_name, full_name, email, status, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE', clock_timestamp())
                        ON CONFLICT (subject) DO UPDATE SET
                            first_name = coalesce(excluded.first_name, current_member.first_name),
                            last_name = coalesce(excluded.last_name, current_member.last_name),
                            full_name = coalesce(excluded.full_name, current_member.full_name),
                            email = coalesce(excluded.email, current_member.email),
                            status = CASE WHEN current_member.status = 'INACTIVE' AND ? THEN 'ACTIVE' ELSE current_member.status END,
                            updated_at = clock_timestamp(),
                            version = current_member.version + 1
                        WHERE current_member.status = 'ACTIVE' OR (current_member.status = 'INACTIVE' AND ?)
                        RETURNING membership_id
                        """,
                (row, rowNum) -> row.getString("membership_id"),
                UUID.randomUUID().toString(),
                subject, firstName, lastName, name, verifiedEmail, allowInactiveOwner, allowInactiveOwner);

        if (rows.size() != 1) {
            throw new BusinessException("CANONICAL_MEMBERSHIP_INACTIVE", HttpStatus.CONFLICT);
        }

        return rows.getFirst();
    }

}
