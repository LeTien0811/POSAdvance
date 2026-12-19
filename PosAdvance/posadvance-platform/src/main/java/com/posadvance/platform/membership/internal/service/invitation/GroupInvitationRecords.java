package com.posadvance.platform.membership.internal.service.invitation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import com.posadvance.platform.workflow.api.ApprovalApi;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class GroupInvitationRecords {
    static final String COMMAND = "GROUP_INVITATION";
    static final String REQUEST = "MEMBERSHIP_INVITATION";
    static final String REVIEW = "MEMBERSHIP_REQUEST_APPROVAL";
    private static final String TABLE = "membership_schema.group_invitation";
    private final JdbcTemplate jdbc;

    /** Truy cập qua method để đi qua CGLIB proxy của @Repository. */
    JdbcTemplate jdbc() {
        return jdbc;
    }
    private final GroupQueryApi groups;
    private final BusinessRoleQueryApi roles;
    private final ScopedPermissionApi permissions;
    private final ApprovalApi approvals;
    private final MemberContextApi members;
    private final ObjectMapper mapper;
    private final InvitationTokens tokens;

    record Row(String id, String groupId, String issuerId, String email, String firstName, String roleId,
            LocalDate start, LocalDate end, String zone, String status, long version, String approvalId,
            String hash, String generation, String tokenHash, Instant expiresAt, String workingId, String memberId,
            String phone, Instant lastSentAt) {}

    private static final RowMapper<Row> MAPPER = (row, index) -> new Row(row.getString("invitation_id"),
            row.getString("group_id"), row.getString("issuer_id"), row.getString("email"), row.getString("first_name"),
            row.getString("role_id"), row.getObject("working_start", LocalDate.class),
            row.getObject("working_end", LocalDate.class), row.getString("zone_id"), row.getString("status"),
            row.getLong("version"), row.getString("approval_id"), row.getString("approval_hash"),
            row.getString("generation"), row.getString("token_hash"),
            row.getTimestamp("expires_at") == null ? null : row.getTimestamp("expires_at").toInstant(),
            row.getString("accepted_working_id"), row.getString("accepted_member_id"),
            row.getString("phone"),
            row.getTimestamp("last_sent_at") == null ? null : row.getTimestamp("last_sent_at").toInstant());

    Row read(String id, boolean lock) {
        return jdbc.query("SELECT * FROM " + TABLE + " WHERE invitation_id = ?" + (lock ? " FOR UPDATE" : ""),
                MAPPER, id).stream().findFirst().orElseThrow(GroupInvitationRecords::denied);
    }

    List<Row> search(String groupId, String email, int size, long offset) {
        return email == null
                ? jdbc.query("SELECT * FROM " + TABLE + " WHERE group_id = ? ORDER BY invitation_id LIMIT ? OFFSET ?",
                        MAPPER, groupId, size, offset)
                : jdbc.query("SELECT * FROM " + TABLE + " WHERE group_id = ? AND email = ? ORDER BY invitation_id LIMIT ? OFFSET ?",
                        MAPPER, groupId, normalize(email), size, offset);
    }

    void requireManager(CurrentActorContext actor, String groupId) {
        // Mã chuẩn đã seed là ROLE_ASSIGN; ROLE_ASSIGNMENT chỉ còn là mã
        // hiển thị cũ, không thay thế quyền gán role thật.
        if (actor == null || !"GROUP".equals(actor.membershipScope()) || !groupId.equals(actor.groupId())
                || !permissions.allowed(actor, REQUEST) || !permissions.allowed(actor, "ROLE_ASSIGN")) throw denied();
    }

    com.posadvance.platform.authorization.api.dto.role.InvitationRoleSnapshot validate(CurrentActorContext actor, String groupId, String roleId,
            LocalDate start, LocalDate end, String zone) {
        requireManager(actor, groupId);
        var group = groups.findById(groupId).filter(g -> "ACTIVE".equals(g.status())).orElseThrow(GroupInvitationRecords::denied);
        InvitationApprovalCommands.checkWorkingTerm(start, end, zone, group.timeZoneId());
        return roles.inspectInvitationRole(actor, roleId, "GROUP", groupId);
    }

    CurrentActorContext issuer(Row row) {
        var proof = approvals.invitationProof(row.approvalId(), row.groupId(), row.issuerId(), row.id(), row.hash());
        if (!COMMAND.equals(proof.commandType())) throw denied();
        try {
            var args = mapper.readTree(proof.proposal());
            var evidence = mapper.readTree(proof.sourceEvidence());
            var issuer = members.resolveWorkflowMember(proof.requester());
            var role = validate(issuer, row.groupId(), row.roleId(), row.start(), row.end(), row.zone());
            if (!args.isArray() || args.size() != 2 || !row.id().equals(args.get(0).asText())
                    || !args.get(1).isIntegralNumber() || !args.get(1).canConvertToLong()
                    || row.version() <= 0 || args.get(1).asLong() != row.version() - 1
                    || !Long.toString(args.get(1).asLong()).equals(evidence.path("invitationVersion").asText())
                    || !row.groupId().equals(evidence.path("groupId").asText())
                    || !row.email().equals(evidence.path("email").asText())
                    || !row.firstName().equals(evidence.path("firstName").asText())
                    || !row.roleId().equals(evidence.path("roleId").asText())
                    || !row.start().toString().equals(evidence.path("workingStart").asText())
                    || !java.util.Objects.equals(row.end() == null ? "" : row.end().toString(), evidence.path("workingEnd").asText())
                    || !row.zone().equals(evidence.path("zone").asText())
                    || !role.version().toString().equals(evidence.path("roleVersion").asText())
                    || !role.permissionFingerprint().equals(evidence.path("rolePermissions").asText())) throw denied();
            return issuer;
        } catch (java.io.IOException ex) {
            throw denied();
        }
    }

    void recipient(Row row, String token, AuthenticatedIdentity recipient) {
        if (!recipient.emailVerified() || recipient.email() == null
                || !row.email().equals(normalize(recipient.email())) || !tokens.matches(token, row.tokenHash())) throw denied();
    }

    void pending(Row row) {
        if (!"PENDING".equals(row.status()) || row.expiresAt() == null || !row.expiresAt().isAfter(Instant.now())) throw denied();
    }

    static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    static BusinessException denied() {
        return new BusinessException("GROUP_INVITATION_DENIED", HttpStatus.FORBIDDEN);
    }

    static BusinessException changed() {
        return new BusinessException("GROUP_INVITATION_CHANGED", HttpStatus.CONFLICT);
    }
}
