package com.posadvance.platform.membership.internal.service.invitation;

import static com.posadvance.platform.membership.internal.service.invitation.GroupInvitationRecords.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import com.posadvance.platform.membership.api.working.JoinWorkingRequest;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.NotificationApi;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.NotificationSource;
import com.posadvance.platform.workflow.api.ApprovalApi;
import com.posadvance.platform.workflow.api.ApprovalCommandHandler;
import com.posadvance.platform.workflow.api.RequiresApproval;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GroupInvitationService implements ApprovalCommandHandler, NotificationSource {
    public record Draft(@NotBlank @Email @Size(max = 255) String email, @NotBlank @Size(max = 255) String firstName,
            @NotBlank String roleId, @NotNull LocalDate workingStart, LocalDate workingEnd, @NotBlank String timezone,
            @Size(max = 40) String phone) {
        public Draft(String email, String firstName, String roleId, LocalDate workingStart, LocalDate workingEnd,
                String timezone) {
            this(email, firstName, roleId, workingStart, workingEnd, timezone, null);
        }
    }
    public record View(String invitationId, String groupId, String roleId, LocalDate start, LocalDate end,
            String timezone, String status, long version, Instant expiresAt, String workingId, String phone) {}

    private final GroupInvitationRecords rows;
    private final CurrentActorContextProvider actors;
    private final GroupQueryApi groups;
    private final AuthorizationFenceApi fences;
    private final NativeIdentityFenceApi identityFence;
    private final InvitationIdentityProvider identities;
    private final InvitationLifecycleService lifecycle;
    private final MemberWorkingWriteApi writer;
    private final MemberContextRepository members;
    private final ApprovalApi approvals;
    private final NotificationApi notifications;
    private final InvitationTokens tokens;
    private final InvitationNotificationLink links;
    private final ObjectMapper mapper;
    private final ObjectProvider<GroupInvitationService> self;
    private final InvitationRecipientEligibilityPolicy eligibility;

    private View view(Row row) {
        String status = "PENDING".equals(row.status()) && !row.expiresAt().isAfter(Instant.now())
                ? "EXPIRED" : row.status();
        return new View(row.id(), row.groupId(), row.roleId(), row.start(), row.end(), row.zone(),
                status, row.version(), row.expiresAt(), row.workingId(), row.phone());
    }

    private Row owned(CurrentActorContext actor, String id, boolean lock) {
        return owned(actor, id, lock, true);
    }

    /**
     * Sửa draft vẫn khóa theo người tạo; gửi/gửi lại thì quản lý đủ quyền
     * cùng Group đều làm được, không khóa cứng issuer.
     */
    private Row owned(CurrentActorContext actor, String id, boolean lock, boolean requireIssuer) {
        Row row = rows.read(id, lock);
        rows.requireManager(actor, row.groupId());
        if (requireIssuer && !row.issuerId().equals(actor.membershipId())) throw denied();
        return row;
    }

    @Transactional
    public View draft(String group, String id, Long expected, Draft input) {
        var actor = actors.current();
        rows.validate(actor, group, input.roleId(), input.workingStart(), input.workingEnd(), input.timezone());
        return fences.withinGroup(group, List.of(actor), List.of(input.roleId()), List.of(), List.of(), () -> {
            rows.validate(actor, group, input.roleId(), input.workingStart(), input.workingEnd(), input.timezone());
            String invitation = id == null ? UUID.randomUUID().toString() : id;
            if (id == null) {
                rows.jdbc().update("""
                        INSERT INTO membership_schema.group_invitation
                          (invitation_id, group_id, issuer_id, email, first_name, role_id, working_start, working_end, zone_id, status, phone)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?)
                        """, invitation, group, actor.membershipId(), normalize(input.email()), input.firstName().trim(),
                        input.roleId(), input.workingStart(), input.workingEnd(), input.timezone(), input.phone());
            } else {
                var row = owned(actor, id, true);
                if (!group.equals(row.groupId()) || !"DRAFT".equals(row.status()) || expected == null
                        || row.version() != expected) throw changed();
                rows.jdbc().update("""
                        UPDATE membership_schema.group_invitation SET email = ?, first_name = ?, role_id = ?,
                          working_start = ?, working_end = ?, zone_id = ?, phone = ?, version = version + 1 WHERE invitation_id = ?
                        """, normalize(input.email()), input.firstName().trim(), input.roleId(), input.workingStart(),
                        input.workingEnd(), input.timezone(), input.phone(), id);
            }
            return view(rows.read(invitation, false));
        });
    }

    @Override public Set<String> types() { return Set.of(COMMAND); }
    @Override public boolean groupScoped() { return true; }

    @Override
    public Prepared prepare(String type, String arguments, CurrentActorContext requester) {
        var values = arguments(arguments);
        var row = owned(requester, values.id(), false, false);
        requireSendVersion(row, values.version());
        if ("PENDING".equals(row.status()))
            InvitationResendPolicy.requireResendable(row.status(), row.expiresAt(), row.lastSentAt(), Instant.now());
        eligibility.requireEligibleByEmail(row.email(), requester.subject());
        var role = rows.validate(requester, row.groupId(), row.roleId(), row.start(), row.end(), row.zone());
        if (row.end() != null && !LocalDate.now(java.time.ZoneId.of(row.zone())).isBefore(row.end())) throw changed();
        return new Prepared(null, null, List.of(), List.of(row.roleId()), List.of(), Map.of(
                "email", row.email(), "firstName", row.firstName(), "roleId", row.roleId(),
                "workingStart", row.start().toString(), "workingEnd", row.end() == null ? "" : row.end().toString(),
                "zone", row.zone(), "roleVersion", role.version().toString(), "rolePermissions", role.permissionFingerprint(),
                "invitationVersion", Long.toString(row.version())));
    }

    private record SendArgs(String id, long version) {}
    private SendArgs arguments(String payload) {
        try {
            var args = mapper.readTree(payload);
            if (args.isArray() && args.size() == 2 && args.get(0).isTextual() && args.get(1).isIntegralNumber()
                    && args.get(1).canConvertToLong()) return new SendArgs(args.get(0).asText(), args.get(1).asLong());
        } catch (java.io.IOException ex) {
            throw changed();
        }
        throw changed();
    }

    @Override
    public Object replay(String type, String arguments) {
        var values = arguments(arguments);
        return self.getObject().send(values.id(), values.version());
    }

    private void requireSendVersion(Row row, long version) {
        // DECLINED/REVOKED không hồi sinh, EXPIRED tạo lời mời mới: chỉ
        // DRAFT (gửi lần đầu) và PENDING (gửi lại) mới qua được.
        if (row.version() != version || !Set.of("DRAFT", "PENDING").contains(row.status())) throw changed();
    }

    @Transactional
    @RequiresApproval(type = COMMAND, requestPermission = REQUEST, approvalPermission = REVIEW)
    public View send(String id, long version) {
        approvals.requireCurrentCommand(COMMAND);
        var actor = actors.current();
        var row = owned(actor, id, true, false);
        requireSendVersion(row, version);
        if ("PENDING".equals(row.status()))
            InvitationResendPolicy.requireResendable(row.status(), row.expiresAt(), row.lastSentAt(), Instant.now());
        eligibility.requireEligibleByEmail(row.email(), actor.subject());
        rows.validate(actor, row.groupId(), row.roleId(), row.start(), row.end(), row.zone());
        if (row.generation() != null) notifications.requireSafeReissue(kind(), id, row.generation());
        String generation = UUID.randomUUID().toString();
        String tokenHash = tokens.hash(tokens.deliveryToken(id, generation));
        var evidence = approvals.currentExecution();
        var expiry = Instant.now().plus(Duration.ofDays(7));
        if (row.end() != null) {
            var workEnd = row.end().atStartOfDay(java.time.ZoneId.of(row.zone())).toInstant();
            if (workEnd.isBefore(expiry)) expiry = workEnd;
        }
        if (!expiry.isAfter(Instant.now())) throw changed();
        rows.jdbc().update("""
                UPDATE membership_schema.group_invitation SET status = 'EXPIRED', version = version + 1
                WHERE group_id = ? AND email = ? AND invitation_id <> ?
                  AND status = 'PENDING' AND expires_at <= CURRENT_TIMESTAMP
                """, row.groupId(), row.email(), id);
        var duplicates = rows.jdbc().queryForObject("""
                SELECT count(*) FROM membership_schema.group_invitation
                WHERE group_id = ? AND email = ? AND invitation_id <> ? AND status = 'PENDING'
                """, Long.class, row.groupId(), row.email(), id);
        if (duplicates != null && duplicates > 0) throw changed();
        // Người gửi/gửi lại trở thành issuer của generation mới để bằng
        // chứng phê duyệt khớp người lập đề xuất hiện hành.
        rows.jdbc().update("""
                UPDATE membership_schema.group_invitation SET status = 'PENDING', version = version + 1,
                    approval_id = ?, approval_hash = ?, generation = ?, token_hash = ?, expires_at = ?,
                    issuer_id = ?, last_sent_at = CURRENT_TIMESTAMP
                WHERE invitation_id = ?
                """, evidence.requestId(), evidence.proposalHash(), generation, tokenHash,
                java.sql.Timestamp.from(expiry), actor.membershipId(), id);
        approvals.bindCurrentResource(id);
        return view(rows.read(id, false));
    }

    @Transactional(readOnly = true)
    public View detail(String id) {
        var row = rows.read(id, false);
        rows.requireManager(actors.current(), row.groupId());
        return view(row);
    }

    @Transactional(readOnly = true)
    public List<View> search(String groupId, String email, int page, int size) {
        rows.requireManager(actors.current(), groupId);
        int limit = Math.clamp(size, 1, 100);
        return rows.search(groupId, email, limit, (long)Math.max(0, page) * limit).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public View inspect(String id, String token) {
        var row = rows.read(id, false);
        // Xác thực người nhận (email đã xác minh + token) trước khi xét hết
        // hạn, đồng bộ inspectStore: chưa chứng minh đúng người nhận thì
        // không lộ trạng thái hết hạn.
        rows.recipient(row, token, identities.currentVerified());
        if (row.expiresAt() == null || !row.expiresAt().isAfter(Instant.now())) {
            throw new com.posadvance.platform.common.exception.BusinessException(
                    "Lời mời đã hết hạn.", org.springframework.http.HttpStatus.GONE, "INVITATION_EXPIRED");
        }
        rows.pending(row);
        rows.issuer(row);
        return view(row);
    }

    @Transactional
    public View accept(String id, String token) {
        var recipient = identities.currentVerified();
        return identityFence.withinUsers(List.of(recipient.userId()), () -> {
            var observed = rows.read(id, false);
            rows.recipient(observed, token, recipient);
            if ("ACCEPTED".equals(observed.status())) return acceptedRetry(observed, recipient.userId());
            rows.pending(observed);
            var issuer = rows.issuer(observed);
            if (issuer.subject().equals(recipient.userId())) throw denied();
            if (!"ACTIVE".equals(groups.lockById(observed.groupId()).status())) throw denied();
            lifecycle.lockParticipants(issuer, recipient);
            return fences.withinGroup(observed.groupId(), List.of(issuer), List.of(observed.roleId()), List.of(), List.of(), () -> {
                var row = rows.read(id, true);
                rows.recipient(row, token, recipient);
                if ("ACCEPTED".equals(row.status())) return acceptedRetry(row, recipient.userId());
                rows.pending(row);
                if (row.version() != observed.version()) throw changed();
                approvals.acceptApprovedInvitation(row.approvalId(), row.groupId(), row.issuerId(), id, row.hash(), () -> {
                    String member = lifecycle.resolveRecipient(recipient);
                    var work = writer.joinWorking(new JoinWorkingRequest(id, MembershipDomain.GROUP, token));
                    rows.jdbc().update("""
                            UPDATE membership_schema.group_invitation SET status = 'ACCEPTED', version = version + 1,
                              accepted_member_id = ?, accepted_working_id = ? WHERE invitation_id = ?
                            """, member, work.workingId(), id);
                });
                return view(rows.read(id, false));
            });
        });
    }

    private View acceptedRetry(Row row, String subject) {
        if (members.findBySubject(subject).filter(member -> member.membershipId().equals(row.memberId())).isEmpty()) throw denied();
        return view(row);
    }

    @Transactional
    public View decline(String id, String token) {
        var recipient = identities.currentVerified();
        return identityFence.withinUsers(List.of(recipient.userId()), () -> {
            var row = rows.read(id, true);
            rows.recipient(row, token, recipient);
            if ("DECLINED".equals(row.status())) return view(row);
            rows.pending(row);
            return changeStatus(row, "DECLINED");
        });
    }

    @Transactional
    public View revoke(String id, long expected) {
        var actor = actors.current();
        var observed = rows.read(id, false);
        rows.requireManager(actor, observed.groupId());
        return fences.withinGroup(observed.groupId(), List.of(actor), List.of(), List.of(), List.of(), () -> {
            var row = rows.read(id, true);
            rows.requireManager(actor, row.groupId());
            if (row.version() != expected || !Set.of("DRAFT", "PENDING", "EXPIRED").contains(row.status())) throw changed();
            return changeStatus(row, "REVOKED");
        });
    }

    private View changeStatus(Row row, String status) {
        rows.jdbc().update("UPDATE membership_schema.group_invitation SET status = ?, version = version + 1 WHERE invitation_id = ?",
                status, row.id());
        // Revoke/decline làm token cũ mất hiệu lực và hủy thư đang xếp hàng.
        notifications.withdrawSource(kind(), row.id());
        return view(rows.read(row.id(), false));
    }

    @Scheduled(cron = "${membership.group.invitation.expiry-cron:0 */5 * * * *}", zone = "UTC")
    @Transactional
    public void expire() {
        rows.jdbc().update("""
                UPDATE membership_schema.group_invitation SET status = 'EXPIRED', version = version + 1
                WHERE invitation_id IN (
                    SELECT invitation_id FROM membership_schema.group_invitation
                    WHERE status = 'PENDING' AND expires_at <= CURRENT_TIMESTAMP
                    ORDER BY expires_at, invitation_id LIMIT 200 FOR UPDATE SKIP LOCKED)
                """);
    }

    @Override public SourceKind kind() { return SourceKind.GROUP_INVITATION; }

    public void enqueueApproved(String id) {
        var row = rows.read(id, false);
        notifications.enqueue(command(row));
    }

    private SendMailCommand command(Row row) {
        return new SendMailCommand(new SourceReference(kind(), row.id(), row.generation()),
                new RecipientReference(RecipientKind.INVITEE, row.id()), TemplateKey.GROUP_INVITATION,
                null, null, row.groupId());
    }

    @Override
    public Content resolve(SendMailCommand command) {
        var row = rows.read(command.source().id(), false);
        rows.pending(row);
        if (!command(row).equals(command)) throw denied();
        rows.issuer(row);
        var group = groups.findById(row.groupId()).orElseThrow(GroupInvitationRecords::denied);
        return new Content(row.email(), Map.of("firstName", row.firstName(), "merchantName", group.name()),
                links.create("group-invitations", row.id(), row.generation(), row.tokenHash()));
    }
}
