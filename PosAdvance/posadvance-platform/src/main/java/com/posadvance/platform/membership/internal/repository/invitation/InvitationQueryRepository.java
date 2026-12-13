package com.posadvance.platform.membership.internal.repository.invitation;

import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.dto.InvitationFacts;
import java.util.List;
import java.util.Optional;
import com.posadvance.platform.membership.internal.dto.session.MerchantSessionResponse.PendingInvitation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class InvitationQueryRepository {
    private final JdbcTemplate jdbc;

    public List<PendingInvitation> findPendingForVerifiedEmail(String email, String membershipId) {
        return jdbc.query("""
                SELECT i.invitation_id, i.target_domain, i.target_id, i.expires_at
                FROM membership_schema.invitation i
                LEFT JOIN membership_schema.invitation_recipient r
                    ON r.invitation_id = i.invitation_id AND r.target_domain = i.target_domain
                WHERE lower(trim(i.email)) = lower(trim(?))
                  AND i.target_domain IN ('MERCHANT', 'STORE')
                  AND i.status = 'PENDING' AND i.expires_at > current_timestamp
                  AND (r.membership_id IS NULL OR r.membership_id = ?)
                UNION ALL
                SELECT gi.invitation_id, 'GROUP', gi.group_id, gi.expires_at
                FROM membership_schema.group_invitation gi
                WHERE gi.email = lower(trim(?)) AND gi.status = 'PENDING'
                  AND gi.expires_at > current_timestamp
                ORDER BY expires_at, invitation_id
                """, (row, index) -> new PendingInvitation(row.getString("invitation_id"),
                row.getString("target_domain"), row.getString("target_id"),
                row.getTimestamp("expires_at").toInstant()), email, membershipId, email);
    }

    public Optional<InvitationFacts> findInvitation(MembershipDomain domain, String targetId, String invitationId) {
        if (domain == MembershipDomain.GROUP) {
            return jdbc.query("""
                    SELECT issuer.subject, invite.status, invite.accepted_member_id, invite.accepted_working_id,
                           invite.expires_at, invite.version
                    FROM membership_schema.group_invitation invite
                    JOIN membership_schema.membership issuer ON issuer.membership_id = invite.issuer_id
                    WHERE invite.group_id = ? AND invite.invitation_id = ?
                    """, (row, index) -> new InvitationFacts(domain, targetId, row.getString(1), null,
                    row.getString(2), row.getString(3), row.getString(4),
                    row.getTimestamp(5) == null ? null : row.getTimestamp(5).toInstant(), row.getLong(6)),
                    targetId, invitationId).stream().findFirst();
        }
        List<InvitationFacts> invitations = jdbc.query("""
                SELECT issuer_subject, binding_version, status, accepted_membership_id,
                       accepted_working_id, accepted_merchant_assignment_id, accepted_store_assignment_id, expires_at, version
                FROM membership_schema.invitation
                WHERE target_domain = ? AND target_id = ? AND invitation_id = ?
                """, (row, index) -> {
                    Long version = row.getObject("version", Long.class);
                    if (version == null) {
                        throw new BusinessException("INVITATION_VERSION_REQUIRED", HttpStatus.CONFLICT);
                    }
                    String assignmentId = row.getString("accepted_working_id");
                    if (assignmentId == null) {
                        assignmentId = row.getString(domain == MembershipDomain.STORE
                                ? "accepted_store_assignment_id" : "accepted_merchant_assignment_id");
                    }
                    var expiresAt = row.getTimestamp("expires_at");
                    return new InvitationFacts(domain, targetId, row.getString("issuer_subject"),
                            row.getObject("binding_version", Long.class), row.getString("status"),
                            row.getString("accepted_membership_id"), assignmentId,
                            expiresAt == null ? null : expiresAt.toInstant(), version);
                }, domain.name(), targetId, invitationId);
        if (invitations.size() != 1) {
            return Optional.empty();
        }
        return Optional.of(invitations.getFirst());
    }
}
