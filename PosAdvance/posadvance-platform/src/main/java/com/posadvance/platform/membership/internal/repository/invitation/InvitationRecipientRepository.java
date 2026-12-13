package com.posadvance.platform.membership.internal.repository.invitation;

import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class InvitationRecipientRepository {
    private final JdbcTemplate jdbc;

    public void reserve(MembershipDomain domain, String invitationId, String targetId, String membershipId) {
        int written = jdbc.update("""
                INSERT INTO membership_schema.invitation_recipient AS current_recipient
                    (target_domain, invitation_id, membership_id, verified_at)
                SELECT target_domain, invitation_id, ?, clock_timestamp()
                FROM membership_schema.invitation
                WHERE target_domain = ? AND invitation_id = ? AND target_id = ?
                  AND status = 'PENDING' AND expires_at > clock_timestamp()
                ON CONFLICT (target_domain, invitation_id) DO UPDATE
                    SET verified_at = current_recipient.verified_at
                    WHERE current_recipient.membership_id = excluded.membership_id
                """, membershipId, domain.name(), invitationId, targetId);
        if (written != 1) {
            throw new BusinessException("CANONICAL_INVITATION_RECIPIENT_CONFLICT", HttpStatus.CONFLICT);
        }
    }

    public void assertRecipient(MembershipDomain domain, String invitationId, String targetId, String membershipId) {
        Boolean validRecipient = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM membership_schema.invitation_recipient r
                    JOIN membership_schema.invitation i
                      ON i.target_domain = r.target_domain AND i.invitation_id = r.invitation_id
                    WHERE r.target_domain = ? AND r.invitation_id = ? AND r.membership_id = ?
                      AND i.target_id = ? AND i.status = 'PENDING' AND i.expires_at > clock_timestamp())
                """, Boolean.class, domain.name(), invitationId, membershipId, targetId);
        if (!Boolean.TRUE.equals(validRecipient)) {
            throw new BusinessException("CANONICAL_INVITATION_RECIPIENT_CONFLICT", HttpStatus.CONFLICT);
        }
    }

    public void clear(MembershipDomain domain, String invitationId) {
        jdbc.update("DELETE FROM membership_schema.invitation_recipient WHERE target_domain = ? AND invitation_id = ?",
                domain.name(), invitationId);
    }
}
