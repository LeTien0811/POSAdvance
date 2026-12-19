package com.posadvance.platform.membership.internal.service.working;

import static com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.internal.dto.renewal.*;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingRenewal;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingRenewalRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class WorkingRenewalService {
    static final String MANAGE = "MEMBERSHIP_MANAGEMENT";
    static final String APPROVE = "MEMBERSHIP_REQUEST_APPROVAL";

    private final MemberWorkingRenewalRepository renewals;
    private final MemberWorkingContextRepository workings;
    private final MemberContextRepository members;
    private final MemberWorkingWriteApiImpl writer;
    private final CurrentActorContextProvider actors;
    private final NativeIdentityFenceApi identities;
    private final ScopedPermissionApi permissions;
    private final com.posadvance.platform.notification.api.NotificationApi notifications;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.workflow.api.WorkflowSourceReconciliationApi> workflow;
    private final BusinessRoleQueryApi roles;
    private final EntityManager entityManager;
    private final ObjectMapper mapper;

    private BusinessException denied() {
        return new BusinessException("RENEWAL_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private BusinessException conflict() {
        return new BusinessException("RENEWAL_STATE_OR_REVISION_CHANGED", HttpStatus.CONFLICT);
    }

    MemberWorkingRenewal find(String id) {
        return renewals.findById(id).orElseThrow(this::denied);
    }

    private MemberWorkingRenewal lock(String id) {
        var renewal = renewals.lockById(id).orElseThrow(this::denied);
        entityManager.refresh(renewal, LockModeType.PESSIMISTIC_WRITE);
        return renewal;
    }

    boolean isProposalCancelled(String id, String contentHash) {
        return renewals.existsByRenewalIdAndStatusAndContentHash(id, CANCELLED, contentHash);
    }

    MemberWorkingContext source(MemberWorkingRenewal renewal) {
        return workings.findByWorkingId(renewal.getWorkingId()).orElseThrow(this::denied);
    }

    @org.springframework.beans.factory.annotation.Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
    private String memberIssuer;

    private String ownMember() {
        SecurityUtils.requireVerifiedEmail();
        var jwt = SecurityUtils.requireAuthenticatedJwt();
        if (jwt.getIssuer() == null || !memberIssuer.equals(jwt.getIssuer().toString()))
            throw denied();
        return members.findBySubject(jwt.getSubject())
                .orElseThrow(this::denied).membershipId();
    }

    private boolean directManager(CurrentActorContext actor, MemberWorkingContext work) {
        if (actor == null || work.getMemberId().equals(actor.membershipId())
                || !work.getWorkingScope().equals(actor.membershipScope())) {
            return false;
        }
        return work.getWorkingSpaceId().equals(switch (work.getWorkingScope()) {
            case "STORE" -> actor.storeId();
            case "MERCHANT" -> actor.merchantId();
            case "GROUP" -> actor.groupId();
            default -> null;
        });
    }

    boolean eligibleReviewer(MemberWorkingRenewal renewal, CurrentActorContext actor) {
        if (actor == null || renewal.getCreatedBy().equals(actor.membershipId())
                || renewal.getMemberId().equals(actor.membershipId())) {
            return false;
        }
        var branch = writer.findBranch(source(renewal), true);
        return switch (renewal.getWorkingScope()) {
            case "STORE" -> ("MERCHANT".equals(actor.membershipScope())
                    && Objects.equals(actor.merchantId(), branch.merchantId()))
                    || ("GROUP".equals(actor.membershipScope()) && actor.groupId() != null
                            && actor.groupId().equals(branch.groupId()));
            case "MERCHANT" -> "GROUP".equals(actor.membershipScope()) && actor.groupId() != null
                    && actor.groupId().equals(branch.groupId());
            default -> false;
        };
    }

    boolean allowsCreatorReview(MemberWorkingRenewal renewal, CurrentActorContext actor) {
        var work = source(renewal);
        if (!renewal.getCreatedBy().equals(actor.membershipId()) || !directManager(actor, work)
                || !permissions.allowed(actor, MANAGE) || !permissions.allowed(actor, APPROVE)
                || renewal.getStatus() != PENDING_APPROVAL)
            return false;
        requireSigned(renewal, renewal.getContentHash());
        var branch = writer.findBranch(work, true);
        if ("GROUP".equals(work.getWorkingScope()))
            return true;
        if (hasHigherManager("GROUP", branch.groupId()))
            return false;
        return !"STORE".equals(work.getWorkingScope()) || !hasHigherManager("MERCHANT", branch.merchantId());
    }

    boolean hasHigherManager(String scope, String spaceId) {
        if (spaceId == null)
            return false;
        var now = Instant.now();
        return workings.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus(scope, spaceId, "WORKING").stream()
                .filter(work -> {
                    var zone = ZoneId.of(work.getTimeZoneId());
                    var today = now.atZone(zone).toLocalDate();
                    return !today.isBefore(work.getWorkingStart())
                            && (work.getWorkingEnd() == null || today.isBefore(work.getWorkingEnd()));
                })
                .anyMatch(work -> "OWNER".equals(work.getMemberType())
                        || roles.hasManagementResponsibility(work.getRoleId(), MANAGE, APPROVE));
    }

    private void requireManager(CurrentActorContext actor, MemberWorkingContext work) {
        if (!directManager(actor, work) || !permissions.allowed(actor, MANAGE))
            throw denied();
    }

    private String hash(MemberWorkingRenewal renewal) {
        try {
            var contents = java.util.Arrays.asList(renewal.getRenewalId(), renewal.getWorkingId(),
                    renewal.getMemberId(),
                    renewal.getWorkingScope(), renewal.getWorkingSpaceId(), renewal.getContentRevision(),
                    renewal.getRoleId(),
                    renewal.getWorkingStart().toString(), renewal.getWorkingEnd().toString(), renewal.getTimeZoneId(),
                    renewal.getDescription());
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(mapper.writeValueAsBytes(contents)));
        } catch (JsonProcessingException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("RENEWAL_HASH_FAILED", ex);
        }
    }

    private void validateTerm(MemberWorkingContext source, LocalDate start, LocalDate end) {
        if (!"STAFF".equals(source.getMemberType()) || source.getWorkingEnd() == null || start == null || end == null
                || start.isBefore(source.getWorkingEnd()) || !end.isAfter(start)) {
            throw new BusinessException("RENEWAL_TERM_INVALID", HttpStatus.BAD_REQUEST);
        }
    }

    @Transactional
    public RenewalResponse draft(String renewalId, RenewalDraftRequest request) {
        var observed = workings.findByWorkingId(request.workingId()).orElseThrow(this::denied);
        return writer.withTarget(observed.getMemberId(), observed.getWorkingScope(), observed.getWorkingSpaceId(),
                MANAGE,
                (actor, member) -> {
                    var work = writer.lockWorking(observed.getWorkingId(), member.membershipId());
                    requireManager(actor, work);
                    validateTerm(work, request.workingStart(), request.workingEnd());
                    String role = request.roleId() == null ? work.getRoleId() : request.roleId();
                    if (!role.equals(work.getRoleId())) {
                        roles.lockAssignableRole(role, member.membershipId(), work.getWorkingScope(),
                                work.getWorkingSpaceId());
                    } else {
                        // Gia hạn giữ nguyên role vẫn là grant cho kỳ mới:
                        // trần classification theo Owner đúng tổ chức của
                        // quản lý lập gia hạn, không grandfather PROTECTED.
                        // Kích hoạt theo lịch sau đó chỉ kiểm tra trạng
                        // thái/pool vì quyết định grant đã qua cổng này.
                        roles.lockRenewalRole(role, member.membershipId(), work.getWorkingScope(),
                                work.getWorkingSpaceId());
                    }
                    MemberWorkingRenewal renewal;
                    if (renewalId == null) {
                        if (renewals.existsByWorkingIdAndStatusIn(work.getWorkingId(),
                                List.of(DRAFT, PENDING_SIGNATURE, PENDING_APPROVAL, APPROVED, APPLIED)))
                            throw conflict();
                        renewal = new MemberWorkingRenewal(work, actor.membershipId());
                    } else {
                        renewal = lock(renewalId);
                        requireCreator(renewal, work, actor);
                        if (renewal.getStatus() != DRAFT || !Objects.equals(request.version(), renewal.getVersion()))
                            throw conflict();
                    }
                    renewal.revise(request.workingStart(), request.workingEnd(), role, request.description());
                    return view(renewals.saveAndFlush(renewal));
                });
    }

    private void requireCreator(MemberWorkingRenewal renewal, MemberWorkingContext work, CurrentActorContext actor) {
        if (!work.getWorkingId().equals(renewal.getWorkingId())
                || !actor.membershipId().equals(renewal.getCreatedBy()))
            throw denied();
    }

    @Transactional
    public RenewalResponse submitOrCancel(String id, RenewalDecisionRequest request, boolean cancel) {
        var observed = source(find(id));
        return writer.withTarget(observed.getMemberId(), observed.getWorkingScope(), observed.getWorkingSpaceId(),
                MANAGE,
                (actor, member) -> {
                    var work = writer.lockWorking(observed.getWorkingId(), member.membershipId());
                    requireManager(actor, work);
                    var renewal = lock(id);
                    requireCreator(renewal, work, actor);
                    if (!Objects.equals(request.version(), renewal.getVersion()))
                        throw conflict();
                    if (cancel) {
                        if (!List.of(DRAFT, PENDING_SIGNATURE, PENDING_APPROVAL, APPROVED).contains(renewal.getStatus())
                                || request.reason() == null || request.reason().isBlank())
                            throw conflict();
                        // DEC-01: khóa working + renewal (cùng thứ tự với APPLY) nên cancel/APPLY
                        // không cùng thắng; APPLIED bị chặn bởi kiểm tra trạng thái ở trên.
                        renewal.cancel(actor.membershipId(), request.reason().trim(), Instant.now());
                        renewals.flush();
                        // Hủy thư xếp hàng/correction nằm cùng transaction outbox; transport
                        // không được gọi tại đây nên lỗi gửi thư không gate cancellation.
                        notifications.withdrawSourceOutcome(
                                com.posadvance.platform.notification.api.NotificationApi.SourceKind.WORKING_RENEWAL,
                                renewal.getRenewalId());
                        // Workflow mail là hệ quả phụ: bean thiếu/lỗi không rollback hủy renewal.
                        if (renewal.getContentHash() != null) {
                            var reconciliation = workflow.getIfAvailable();
                            if (reconciliation != null) {
                                try {
                                    reconciliation.withdrawSourceMail(RenewalApprovalExecution.COMMAND,
                                            renewal.getRenewalId(), renewal.getContentHash());
                                } catch (RuntimeException ignored) {
                                    // Source đã CANCELLED nên resolve thư workflow sẽ fail-closed khi gửi.
                                }
                            }
                        }
                    } else {
                        if (renewal.getStatus() != DRAFT)
                            throw conflict();
                        validateTerm(work, renewal.getWorkingStart(), renewal.getWorkingEnd());
                        renewal.submit(hash(renewal), Instant.now());
                    }
                    return view(renewals.saveAndFlush(renewal));
                });
    }

    @Transactional
    public RenewalResponse returnUnsignedToDraft(String id, RenewalDecisionRequest request) {
        var observed = source(find(id));
        return writer.withTarget(observed.getMemberId(), observed.getWorkingScope(), observed.getWorkingSpaceId(),
                MANAGE,
                (actor, member) -> {
                    var work = writer.lockWorking(observed.getWorkingId(), member.membershipId());
                    requireManager(actor, work);
                    var renewal = lock(id);
                    requireCreator(renewal, work, actor);
                    if (renewal.getStatus() != PENDING_SIGNATURE
                            || !Objects.equals(request.version(), renewal.getVersion())
                            || request.reason() == null || request.reason().isBlank())
                        throw conflict();
                    renewal.returnUnsignedToDraft(actor.membershipId(), request.reason(), Instant.now());
                    return view(renewals.saveAndFlush(renewal));
                });
    }

    @Transactional
    public RenewalResponse respond(String id, RenewalDecisionRequest request, boolean reject) {
        String memberId = ownMember();
        var observed = find(id);
        if (!memberId.equals(observed.getMemberId()))
            throw denied();
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        return identities.withinUsers(List.of(subject), () -> {
            var work = source(observed);
            var branch = writer.findBranch(work, true);
            writer.lockBranch(branch);
            if (!branch.equals(writer.findBranch(work, true)))
                throw denied();
            var member = members.lockMember(memberId, subject).orElseThrow(this::denied);
            entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
            if (!"ACTIVE".equals(member.status()) && !("INACTIVE".equals(member.status())
                    && "WORK_ENDED".equals(member.statusReason())
                    && !"ADMIN_LOCK".equals(member.statusOrigin())))
                throw denied();
            writer.lockWorking(observed.getWorkingId(), memberId);
            var renewal = lock(id);
            if (!memberId.equals(renewal.getMemberId()) || renewal.getStatus() != PENDING_SIGNATURE
                    || !Objects.equals(request.version(), renewal.getVersion()))
                throw conflict();
            if (reject) {
                if (request.reason() == null || request.reason().isBlank())
                    throw conflict();
                renewal.decide(REJECTED, memberId, request.reason(), Instant.now());
            } else {
                if (!Boolean.TRUE.equals(request.confirmed())
                        || !Objects.equals(request.contentHash(), renewal.getContentHash())
                        || !hash(renewal).equals(renewal.getContentHash()))
                    throw conflict();
                renewal.sign(Instant.now());
            }
            return view(renewals.saveAndFlush(renewal));
        });
    }

    void validateForApproval(MemberWorkingRenewal renewal, CurrentActorContext requester, String contentHash) {
        var work = source(renewal);
        requireManager(requester, work);
        requireCreator(renewal, work, requester);
        validateTerm(work, renewal.getWorkingStart(), renewal.getWorkingEnd());
        requireSigned(renewal, contentHash);
        if (renewal.getStatus() != PENDING_APPROVAL)
            throw conflict();
    }

    private void requireSigned(MemberWorkingRenewal renewal, String contentHash) {
        if (renewal.getSignedAt() == null || !Objects.equals(renewal.getSignedRevision(), renewal.getContentRevision())
                || !hash(renewal).equals(renewal.getContentHash())
                || !Objects.equals(contentHash, renewal.getContentHash()))
            throw conflict();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public RenewalResponse applyDecision(String id, String signedHash, CurrentActorContext requester,
            CurrentActorContext reviewer, String reason) {
        var renewal = lock(id);
        validateForApproval(renewal, requester, signedHash);
        if ((!eligibleReviewer(renewal, reviewer) && !allowsCreatorReview(renewal, reviewer))
                || !permissions.allowed(reviewer, APPROVE))
            throw denied();
        renewal.decide(APPROVED, reviewer.membershipId(), reason, Instant.now());
        return view(renewals.saveAndFlush(renewal));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void rejectFromWorkflow(String id, String signedHash, String reviewerId, String reason) {
        var renewal = lock(id);
        if (renewal.getStatus() != PENDING_APPROVAL)
            return;
        requireSigned(renewal, signedHash);
        renewal.decide(REJECTED, reviewerId, reason, Instant.now());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void returnFromWorkflow(String id, String signedHash, String reviewerId, String reason) {
        var previous = lock(id);
        if (previous.getStatus() != PENDING_APPROVAL)
            return;
        requireSigned(previous, signedHash);
        previous.decide(REJECTED, reviewerId, reason, Instant.now());
        renewals.saveAndFlush(previous);
        var revision = new MemberWorkingRenewal(source(previous), previous.getCreatedBy());
        revision.revise(previous.getWorkingStart(), previous.getWorkingEnd(), previous.getRoleId(),
                previous.getDescription());
        revision.referencePrevious(id);
        renewals.saveAndFlush(revision);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void applyScheduledRenewal(String id, Instant asOf) {
        var observed = find(id);
        if (observed.getStatus() != APPROVED)
            return;
        var source = source(observed);
        var subject = members.findById(source.getMemberId()).orElseThrow(this::denied).subject();
        identities.withinUsers(List.of(subject), () -> {
            var branch = writer.findBranch(source, true);
            writer.lockBranch(branch);
            if (!branch.equals(writer.findBranch(source, true)))
                throw denied();
            var member = members.lockMember(source.getMemberId(), subject).orElseThrow(this::denied);
            entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
            var oldWork = writer.lockWorking(source.getWorkingId(), member.membershipId());
            var renewal = lock(id);
            if (renewal.getStatus() != APPROVED)
                return null;
            requireSigned(renewal, renewal.getContentHash());
            validateTerm(oldWork, renewal.getWorkingStart(), renewal.getWorkingEnd());
            if (!Objects.equals(oldWork.getTimeZoneId(), renewal.getTimeZoneId()))
                throw conflict();
            LocalDate today = asOf.atZone(ZoneId.of(renewal.getTimeZoneId())).toLocalDate();
            if (today.isBefore(renewal.getWorkingStart()) || !today.isBefore(renewal.getWorkingEnd()))
                return null;
            if (workings.existsByMemberIdAndCreatedAtAfter(member.membershipId(), oldWork.getCreatedAt()))
                throw conflict();
            if (workings.findByMemberIdAndWorkingStatusIn(member.membershipId(), List.of("PENDING", "WORKING"))
                    .stream().anyMatch(work -> !oldWork.getWorkingId().equals(work.getWorkingId())))
                throw conflict();
            if (!"ACTIVE".equals(member.status()) && !("INACTIVE".equals(member.status())
                    && "WORK_ENDED".equals(member.statusReason())
                    && !"ADMIN_LOCK".equals(member.statusOrigin())))
                throw conflict();
            roles.lockRoleForScheduledActivation(renewal.getRoleId(), renewal.getWorkingScope(), branch.merchantId(),
                    branch.groupId());
            String system = "SYSTEM_WORKING_SCHEDULER";
            if (!"INACTIVE".equals(oldWork.getWorkingStatus())) {
                String before = writer.snapshot(oldWork, member);
                oldWork.changeStatus("INACTIVE", system);
                entityManager.flush();
                writer.writeHistory(oldWork, member, branch, system, "RENEW_CLOSE", before, id);
            }
            var next = workings.save(MemberWorkingContext.builder()
                    .memberId(member.membershipId()).memberType("STAFF").workingScope(oldWork.getWorkingScope())
                    .workingSpaceId(oldWork.getWorkingSpaceId()).invitationDomain(oldWork.getInvitationDomain())
                    .roleId(renewal.getRoleId()).workingStart(today).workingEnd(renewal.getWorkingEnd())
                    .timeZoneId(renewal.getTimeZoneId()).workingStatus("WORKING").createdBy(system).build());
            member.status("ACTIVE").statusReason(null).statusOrigin(null);
            entityManager.flush();
            writer.writeHistory(next, member, branch, system, "RENEW_OPEN", null, id);
            renewal.apply(next.getWorkingId(), asOf);
            writer.reconcileNativeStore(next, member);
            return null;
        });
    }

    @Transactional(readOnly = true)
    public Page<RenewalResponse> own(Pageable pageable) {
        String memberId = ownMember();
        requireOwnReadAccess(memberId);
        return renewals.findByMemberIdOrderByCreatedAtDesc(memberId, pageable).map(this::view);
    }

    @Transactional(readOnly = true)
    public Page<RenewalResponse> managed(Pageable pageable) {
        var actor = actors.current();
        if (!permissions.allowed(actor, MANAGE) || actor.membershipScope() == null)
            throw denied();
        String space = switch (actor.membershipScope()) {
            case "STORE" -> actor.storeId();
            case "MERCHANT" -> actor.merchantId();
            case "GROUP" -> actor.groupId();
            default -> null;
        };
        if (space == null)
            throw denied();
        return renewals.findByWorkingScopeAndWorkingSpaceIdAndMemberIdNotOrderByCreatedAtDescRenewalIdDesc(
                actor.membershipScope(), space, actor.membershipId(), pageable).map(this::view);
    }

    @Transactional(readOnly = true)
    public RenewalResponse detail(String id) {
        var renewal = find(id);
        if (renewal.getMemberId().equals(ownMember())) {
            requireOwnReadAccess(renewal.getMemberId());
            if (List.of(DRAFT, PENDING_SIGNATURE, PENDING_APPROVAL, APPROVED).contains(renewal.getStatus())) {
                writer.findBranch(source(renewal), true);
            }
        } else {
            var actor = actors.current();
            if (!(directManager(actor, source(renewal)) && permissions.allowed(actor, MANAGE))
                    && !(eligibleReviewer(renewal, actor) && permissions.allowed(actor, APPROVE)))
                throw denied();
        }
        return view(renewal);
    }

    private void requireOwnReadAccess(String memberId) {
        var member = members.findById(memberId).orElseThrow(this::denied);
        if (!"ACTIVE".equals(member.status()) && !("INACTIVE".equals(member.status())
                && "WORK_ENDED".equals(member.statusReason())
                && !"ADMIN_LOCK".equals(member.statusOrigin())))
            throw denied();
        var current = workings.findByMemberIdAndWorkingStatusIn(memberId, List.of("PENDING", "WORKING"));
        if (current.size() > 1)
            throw denied();
        if (!current.isEmpty())
            writer.findBranch(current.getFirst(), true);
    }

    private RenewalResponse view(MemberWorkingRenewal row) {
        return new RenewalResponse(row.getRenewalId(), row.getWorkingId(), row.getMemberId(), row.getWorkingScope(),
                row.getWorkingSpaceId(), row.getRoleId(), row.getWorkingStart(), row.getWorkingEnd(),
                row.getTimeZoneId(),
                row.getDescription(), row.getStatus(), row.getContentRevision(), row.getContentHash(),
                row.getSignedAt(),
                row.getDecidedAt(), row.getDecidedBy(), row.getDecisionReason(), row.getNewWorkingId(),
                row.getPreviousRenewalId(), row.getVersion(),
                row.getCancelledBy(), row.getCancellationReason(), row.getCancelledAt());
    }
}
