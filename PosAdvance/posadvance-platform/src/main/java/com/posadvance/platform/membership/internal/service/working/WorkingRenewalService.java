package com.posadvance.platform.membership.internal.service.working;

import static com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.internal.dto.renewal.*;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import com.posadvance.platform.membership.internal.entity.MemberWorkingRenewal;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingHistoryRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingRenewalRepository;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gia hạn kỳ làm việc theo WorkingContext (commit 3/6, REN-01..07).
 *
 * Thứ tự giữ nguyên: Staff lập đơn (DRAFT) -> gửi member ký đúng revision
 * (PENDING_SIGNATURE) -> member ký (PENDING_APPROVAL) -> quản lý trong nhánh
 * duyệt (APPROVED) -> scheduler áp dụng tạo kỳ mới riêng (APPLIED). Không
 * đảo transition, không ký thay member, sửa sau khi ký tăng revision, xóa
 * chữ ký và quay về DRAFT để ký lại. Hủy được mọi trạng thái trước APPLIED
 * kể cả APPROVED chưa áp dụng (DEC-04); người lập không tự duyệt trừ ngoại
 * lệ DEC-03 khi không còn quản lý đủ điều kiện nào khác trong nhánh.
 *
 * Quyền thật đã seed tại HEAD: lập/duyệt/hủy STAFF_MANAGE hoặc
 * MEMBER_MANAGE, xem quản lý thêm STAFF_READ/MEMBER_READ/
 * MEMBERSHIP_DIRECTORY. MEMBERSHIP_MANAGEMENT/MEMBERSHIP_REQUEST_APPROVAL
 * cũ không có seed nên không còn dùng; không seed mã mới. Role kỳ mới giữ
 * nguyên roleId kỳ hiện tại, đổi role là thao tác riêng (commit 2).
 *
 * Ma trận nhánh: GROUP xử lý kỳ GROUP/Merchant/Store trong Group, MERCHANT
 * xử lý kỳ Merchant/Store thuộc Merchant, STORE chỉ kỳ chính Store; header
 * WorkingContext của tab phải chứa kỳ đích, không chéo Merchant/Store anh
 * em. Khóa theo thứ tự toàn cục: identity fence -> branch Group/Merchant/
 * Store -> role -> working/renewal -> assignment (withTarget của commit 2
 * giữ identity/branch/member, service khóa role trước working/renewal).
 */
@Service
@RequiredArgsConstructor
public class WorkingRenewalService {
    /** Cặp quyền quản lý thật; dấu phẩy là any-of cho workflow approval. */
    static final String MANAGE = "STAFF_MANAGE,MEMBER_MANAGE";
    static final String APPROVE = MANAGE;
    static final List<String> MANAGE_PERMISSIONS = List.of("STAFF_MANAGE", "MEMBER_MANAGE");
    static final List<String> READ_PERMISSIONS = List.of("STAFF_READ", "MEMBER_READ",
            "MEMBERSHIP_DIRECTORY", "STAFF_MANAGE", "MEMBER_MANAGE");
    /** Đơn còn sống: APPLIED/REJECTED/CANCELLED là terminal, không chặn đơn mới. */
    static final List<WorkingRenewalStatus> LIVE_STATUSES = List.of(
            DRAFT, PENDING_SIGNATURE, PENDING_APPROVAL, APPROVED);

    private final MemberWorkingRenewalRepository renewals;
    private final MemberWorkingContextRepository workings;
    private final MemberWorkingHistoryRepository histories;
    private final MemberContextRepository members;
    private final MemberWorkingWriteApiImpl writer;
    private final CurrentActorContextProvider actors;
    private final NativeIdentityFenceApi identities;
    private final ScopedPermissionApi permissions;
    private final com.posadvance.platform.notification.api.NotificationApi notifications;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.workflow.api.WorkflowSourceReconciliationApi> workflow;
    private final BusinessRoleQueryApi roles;
    private final OrganizationBranchApi branches;
    private final EntityManager entityManager;
    private final ObjectMapper mapper;

    private BusinessException denied() {
        return new BusinessException("RENEWAL_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private BusinessException notFound() {
        // Anti-enumeration cho endpoint tự phục vụ: đơn của người khác và
        // đơn không tồn tại dùng chung một lỗi 404.
        return new BusinessException("Không tìm thấy đơn gia hạn.", HttpStatus.NOT_FOUND, "RENEWAL_NOT_FOUND");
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

    /** Merchant đích trong nhánh của đơn, cho workflow approval. */
    String branchMerchantId(MemberWorkingRenewal renewal) {
        return writer.findBranch(source(renewal), true).merchantId();
    }

    @org.springframework.beans.factory.annotation.Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
    private String memberIssuer;

    private String ownMember() {
        SecurityUtils.requireVerifiedEmail();
        var jwt = SecurityUtils.requireAuthenticatedJwt();
        if (jwt.getIssuer() == null || !memberIssuer.equals(jwt.getIssuer().toString()))
            throw notFound();
        return members.findBySubject(jwt.getSubject())
                .orElseThrow(this::notFound).membershipId();
    }

    private boolean anyAllowed(CurrentActorContext actor, List<String> codes) {
        if (actor == null) return false;
        for (String code : codes) {
            if (permissions.allowed(actor, code)) return true;
        }
        return false;
    }

    /**
     * Quản lý trong nhánh của kỳ đích: GROUP xuống Merchant/Store con,
     * MERCHANT xuống Store con, STORE chỉ chính Store. Tái dùng
     * targetBranch của commit 2 (kiểm tra tổ chức ACTIVE + nhánh) thay vì
     * tự suy từ selector client; kỳ của chính actor không bao giờ qua.
     */
    private boolean branchManager(CurrentActorContext actor, MemberWorkingContext work) {
        if (actor == null || actor.membershipId() == null
                || work.getMemberId().equals(actor.membershipId())) {
            return false;
        }
        try {
            writer.targetBranch(actor, work.getWorkingScope(), work.getWorkingSpaceId());
            return true;
        } catch (BusinessException ex) {
            return false;
        }
    }

    private void requireBranchManager(CurrentActorContext actor, MemberWorkingContext work) {
        if (!branchManager(actor, work) || !anyAllowed(actor, MANAGE_PERMISSIONS))
            throw denied();
        // Rào self/Owner/SYSTEM_ADMIN/cấp trên như danh bạ commit 2.
        writer.requireMutableTarget(actor, work);
    }

    /**
     * Header WorkingContext của tab phải chứa kỳ đích: tab MERCHANT A không
     * thao tác kỳ Store thuộc Merchant B dù cùng Group, tab STORE không
     * thao tác kỳ Merchant/Store anh em. Thiếu header thì mặc định phạm vi
     * gốc của actor (tương thích client cũ) nhưng vẫn bị khóa bởi nhánh.
     */
    private void requireContextContains(CurrentActorContext actor, String contextType, String contextId,
            MemberWorkingContext work) {
        var context = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        var branch = writer.findBranch(work, true);
        boolean contained = switch (context.contextType()) {
            case "GROUP" -> context.groupId() != null && context.groupId().equals(branch.groupId());
            case "MERCHANT" -> context.merchantId() != null
                    && context.merchantId().equals(branch.merchantId());
            case "STORE" -> "STORE".equals(work.getWorkingScope())
                    && Objects.equals(context.storeId(), work.getWorkingSpaceId());
            default -> false;
        };
        if (!contained) throw denied();
    }

    boolean eligibleReviewer(MemberWorkingRenewal renewal, CurrentActorContext actor) {
        if (actor == null || renewal.getCreatedBy().equals(actor.membershipId())
                || renewal.getMemberId().equals(actor.membershipId())) {
            return false;
        }
        var work = source(renewal);
        return branchManager(actor, work) && anyAllowed(actor, MANAGE_PERMISSIONS)
                && WorkingTermPolicy.scopeRank(actor.membershipScope())
                        >= WorkingTermPolicy.scopeRank(work.getWorkingScope());
    }

    boolean allowsCreatorReview(MemberWorkingRenewal renewal, CurrentActorContext actor) {
        var work = source(renewal);
        if (actor == null || !renewal.getCreatedBy().equals(actor.membershipId())
                || !branchManager(actor, work) || !anyAllowed(actor, MANAGE_PERMISSIONS)
                || renewal.getStatus() != PENDING_APPROVAL)
            return false;
        requireSigned(renewal, renewal.getContentHash());
        // DEC-03: chỉ khi không còn quản lý đủ điều kiện nào khác ở cùng
        // cấp đích hoặc cấp trên trong nhánh; cấp trên tạm khóa/thiếu quyền
        // vẫn tính là quản lý nên không tự biến người lập thành cao nhất.
        return !hasOtherEligibleManager(work, renewal.getCreatedBy(), renewal.getMemberId());
    }

    boolean hasHigherManager(String scope, String spaceId) {
        if (spaceId == null)
            return false;
        var now = Instant.now();
        return workings.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus(scope, spaceId, "WORKING").stream()
                .filter(work -> effectiveWorking(work, now))
                .anyMatch(work -> "OWNER".equals(work.getMemberType())
                        || roles.hasManagementResponsibility(work.getRoleId(), "STAFF_MANAGE", "MEMBER_MANAGE"));
    }

    private boolean effectiveWorking(MemberWorkingContext work, Instant now) {
        var zone = ZoneId.of(work.getTimeZoneId());
        var today = now.atZone(zone).toLocalDate();
        return !today.isBefore(work.getWorkingStart())
                && (work.getWorkingEnd() == null || today.isBefore(work.getWorkingEnd()));
    }

    /** Còn quản lý khác (trừ người lập và member) ở cấp đích/cấp trên không. */
    private boolean hasOtherEligibleManager(MemberWorkingContext work, String creatorId, String memberId) {
        var branch = writer.findBranch(work, true);
        var places = new java.util.ArrayList<String[]>();
        places.add(new String[] { work.getWorkingScope(), work.getWorkingSpaceId() });
        if ("STORE".equals(work.getWorkingScope()) && branch.merchantId() != null)
            places.add(new String[] { "MERCHANT", branch.merchantId() });
        if (!"GROUP".equals(work.getWorkingScope()) && branch.groupId() != null)
            places.add(new String[] { "GROUP", branch.groupId() });
        var now = Instant.now();
        for (String[] place : places) {
            boolean found = workings
                    .findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus(place[0], place[1], "WORKING").stream()
                    .filter(candidate -> effectiveWorking(candidate, now))
                    .filter(candidate -> !creatorId.equals(candidate.getMemberId())
                            && !memberId.equals(candidate.getMemberId()))
                    .anyMatch(candidate -> "OWNER".equals(candidate.getMemberType())
                            || roles.hasManagementResponsibility(candidate.getRoleId(),
                                    "STAFF_MANAGE", "MEMBER_MANAGE"));
            if (found) return true;
        }
        return false;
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

    /** Hành động lịch sử gần nhất của kỳ, dùng phân biệt EXPIRE tự nhiên. */
    private String latestHistoryAction(String workingId) {
        var page = histories.findByWorkingIdOrderByChangedAtDesc(workingId,
                org.springframework.data.domain.PageRequest.of(0, 1));
        return page.isEmpty() ? null : page.getContent().getFirst().getAction();
    }

    /**
     * Điều kiện lập đơn: kỳ WORKING hiệu lực có workingEnd, hoặc vừa hết
     * hạn tự nhiên (EXPIRE, kể cả scheduler chưa chạy) và member chưa có kỳ
     * PENDING/WORKING mới. Kỳ Không thời hạn (workingEnd null), kỳ PENDING
     * chưa bắt đầu và kỳ bị terminate chủ động đều bị chặn 409.
     */
    void validateRenewable(MemberWorkingContext work, Membership member) {
        if (!"STAFF".equals(work.getMemberType())) {
            throw new BusinessException("Không gia hạn kỳ của Owner hoặc quản trị hệ thống.",
                    HttpStatus.FORBIDDEN, "WORKING_OWNER_PROTECTED");
        }
        if (work.getWorkingEnd() == null) {
            throw new BusinessException("Kỳ làm việc Không thời hạn nên không cần gia hạn.",
                    HttpStatus.CONFLICT, "RENEWAL_UNLIMITED_TERM");
        }
        LocalDate today = WorkingTermPolicy.todayIn(work.getTimeZoneId());
        String effective = WorkingTermPolicy.effectiveStatus(work.getWorkingStatus(),
                work.getWorkingStart(), work.getWorkingEnd(), today);
        if ("PENDING".equals(effective)) {
            throw new BusinessException("Kỳ làm việc chưa bắt đầu nên chưa lập đơn gia hạn.",
                    HttpStatus.CONFLICT, "RENEWAL_TERM_NOT_STARTED");
        }
        if ("INACTIVE".equals(effective)) {
            boolean naturalExpiry = !today.isBefore(work.getWorkingEnd())
                    && (!"INACTIVE".equals(work.getWorkingStatus())
                            || "EXPIRE".equals(latestHistoryAction(work.getWorkingId())));
            if (!naturalExpiry) {
                throw new BusinessException(
                        "Kỳ làm việc đã bị chấm dứt chủ động nên không gia hạn được.",
                        HttpStatus.CONFLICT, "RENEWAL_TERMINATED_TERM");
            }
            boolean hasNewerTerm = workings
                    .findByMemberIdAndWorkingStatusIn(member.membershipId(), List.of("PENDING", "WORKING"))
                    .stream()
                    .anyMatch(other -> !work.getWorkingId().equals(other.getWorkingId())
                            && !"INACTIVE".equals(WorkingTermPolicy.effectiveStatus(
                                    other.getWorkingStatus(), other.getWorkingStart(),
                                    other.getWorkingEnd(),
                                    WorkingTermPolicy.todayIn(other.getTimeZoneId()))));
            if (hasNewerTerm) {
                throw new BusinessException("Thành viên đã có kỳ làm việc mới nên không gia hạn kỳ cũ.",
                        HttpStatus.CONFLICT, "RENEWAL_NEWER_TERM_EXISTS");
            }
        }
        requireMemberRenewable(member);
    }

    private void requireMemberRenewable(Membership member) {
        boolean active = "ACTIVE".equals(member.status());
        boolean workEnded = "INACTIVE".equals(member.status())
                && "WORK_ENDED".equals(member.statusReason())
                && !"ADMIN_LOCK".equals(member.statusOrigin());
        if (!active && !workEnded) {
            throw new BusinessException("Tài khoản thành viên đang bị khóa hoặc đình chỉ.",
                    HttpStatus.CONFLICT, "RENEWAL_MEMBER_INACTIVE");
        }
    }

    private void validateTerm(MemberWorkingContext source, LocalDate start, LocalDate end) {
        LocalDate today = WorkingTermPolicy.todayIn(source.getTimeZoneId());
        if (source.getWorkingEnd() == null || start == null || end == null
                || start.isBefore(source.getWorkingEnd()) || !end.isAfter(start)
                || !end.isAfter(today)) {
            throw new BusinessException("RENEWAL_TERM_INVALID", HttpStatus.BAD_REQUEST);
        }
    }

    /** Snapshot đơn gia hạn cho history/audit before-after cùng transaction. */
    private String snapshot(MemberWorkingRenewal renewal, CurrentActorContext actor) {
        try {
            var snapshot = new LinkedHashMap<String, Object>();
            snapshot.put("renewal", view(renewal));
            if (actor != null) {
                snapshot.put("actorMembershipId", actor.membershipId());
                snapshot.put("actorScope", actor.membershipScope());
                snapshot.put("actorGroupId", actor.groupId());
                snapshot.put("actorMerchantId", actor.merchantId());
                snapshot.put("actorStoreId", actor.storeId());
            }
            return mapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("RENEWAL_HISTORY_SERIALIZATION_FAILED", ex);
        }
    }

    private void writeHistory(MemberWorkingContext work, MemberWorkingRenewal renewal, String actorId,
            CurrentActorContext actor, String action, String before, String reason) {
        var branch = writer.findBranch(work, false);
        histories.save(MemberWorkingHistory.builder().workingId(work.getWorkingId())
                .memberId(work.getMemberId()).workingScope(work.getWorkingScope())
                .workingSpaceId(work.getWorkingSpaceId()).groupId(branch.groupId())
                .merchantId(branch.merchantId()).storeId(branch.storeId()).action(action)
                .beforeSnapshot(before).afterSnapshot(snapshot(renewal, actor))
                .changedBy(actorId).reason(reason).build());
    }

    @Transactional
    public RenewalResponse draft(String renewalId, RenewalDraftRequest request) {
        return draft(renewalId, request, null, null);
    }

    @Transactional
    public RenewalResponse draft(String renewalId, RenewalDraftRequest request,
            String contextType, String contextId) {
        var observed = workings.findByWorkingId(request.workingId()).orElseThrow(this::denied);
        return writer.withTarget(observed.getMemberId(), observed.getWorkingScope(), observed.getWorkingSpaceId(),
                MANAGE_PERMISSIONS,
                (actor, member) -> {
                    requireContextContains(actor, contextType, contextId, observed);
                    // Khóa role trước working/renewal theo thứ tự toàn cục;
                    // role kỳ mới giữ nguyên nên khóa đúng role hiện tại.
                    roles.lockRenewalRole(observed.getRoleId(), member.membershipId(),
                            observed.getWorkingScope(), observed.getWorkingSpaceId());
                    var work = writer.lockWorking(observed.getWorkingId(), member.membershipId());
                    requireBranchManager(actor, work);
                    if (!Objects.equals(work.getRoleId(), observed.getRoleId())) throw conflict();
                    if (request.roleId() != null && !request.roleId().equals(work.getRoleId())) {
                        throw new BusinessException(
                                "Gia hạn giữ nguyên vai trò hiện tại; đổi vai trò là thao tác riêng trong danh bạ.",
                                HttpStatus.CONFLICT, "RENEWAL_ROLE_CHANGE_SEPARATE");
                    }
                    validateRenewable(work, member);
                    validateTerm(work, request.workingStart(), request.workingEnd());
                    MemberWorkingRenewal renewal;
                    String before;
                    String action;
                    if (renewalId == null) {
                        if (renewals.existsByWorkingIdAndStatusIn(work.getWorkingId(), LIVE_STATUSES))
                            throw new BusinessException(
                                    "Kỳ làm việc đã có đơn gia hạn đang xử lý, hãy mở đơn hiện hữu.",
                                    HttpStatus.CONFLICT, "RENEWAL_LIVE_EXISTS");
                        renewal = new MemberWorkingRenewal(work, actor.membershipId());
                        before = null;
                        action = "RENEWAL_CREATE";
                    } else {
                        renewal = lock(renewalId);
                        requireCreator(renewal, work, actor);
                        // Sửa được khi DRAFT, chờ ký và cả sau khi member đã
                        // ký (PENDING_APPROVAL): revision tăng, chữ ký cũ bị
                        // xóa, đơn về DRAFT và member phải ký lại revision mới.
                        if (!List.of(DRAFT, PENDING_SIGNATURE, PENDING_APPROVAL).contains(renewal.getStatus())
                                || !Objects.equals(request.version(), renewal.getVersion()))
                            throw conflict();
                        before = snapshot(renewal, actor);
                        action = "RENEWAL_REVISE";
                    }
                    renewal.revise(request.workingStart(), request.workingEnd(), work.getRoleId(),
                            request.description());
                    MemberWorkingRenewal saved;
                    try {
                        saved = renewals.saveAndFlush(renewal);
                    } catch (org.springframework.dao.DataIntegrityViolationException ex) {
                        // Partial unique V5_136 thắng cuộc đua tạo hai đơn sống.
                        throw new BusinessException(
                                "Kỳ làm việc đã có đơn gia hạn đang xử lý, hãy mở đơn hiện hữu.",
                                HttpStatus.CONFLICT, "RENEWAL_LIVE_EXISTS");
                    }
                    writeHistory(work, saved, actor.membershipId(), actor, action, before,
                            request.description());
                    return view(saved);
                });
    }

    private void requireCreator(MemberWorkingRenewal renewal, MemberWorkingContext work, CurrentActorContext actor) {
        if (!work.getWorkingId().equals(renewal.getWorkingId())
                || !actor.membershipId().equals(renewal.getCreatedBy()))
            throw denied();
    }

    @Transactional
    public RenewalResponse submitOrCancel(String id, RenewalDecisionRequest request, boolean cancel) {
        return submitOrCancel(id, request, cancel, null, null);
    }

    @Transactional
    public RenewalResponse submitOrCancel(String id, RenewalDecisionRequest request, boolean cancel,
            String contextType, String contextId) {
        var observed = source(find(id));
        return writer.withTarget(observed.getMemberId(), observed.getWorkingScope(), observed.getWorkingSpaceId(),
                MANAGE_PERMISSIONS,
                (actor, member) -> {
                    requireContextContains(actor, contextType, contextId, observed);
                    if (!cancel) {
                        // Gửi ký khóa role trước working/renewal và xét lại
                        // trần grant; hủy không khóa role để luôn hủy được.
                        roles.lockRenewalRole(observed.getRoleId(), member.membershipId(),
                                observed.getWorkingScope(), observed.getWorkingSpaceId());
                    }
                    var work = writer.lockWorking(observed.getWorkingId(), member.membershipId());
                    requireBranchManager(actor, work);
                    var renewal = lock(id);
                    if (!work.getWorkingId().equals(renewal.getWorkingId())) throw denied();
                    // Gửi ký chỉ người lập; hủy thì người lập hoặc quản lý
                    // khác trong nhánh đều hủy được kèm lý do (DEC-04).
                    if (!cancel) requireCreator(renewal, work, actor);
                    if (!Objects.equals(request.version(), renewal.getVersion()))
                        throw conflict();
                    String before = snapshot(renewal, actor);
                    if (cancel) {
                        if (!LIVE_STATUSES.contains(renewal.getStatus())
                                || request.reason() == null || request.reason().isBlank())
                            throw conflict();
                        // Khóa working + renewal cùng thứ tự với APPLY nên
                        // cancel/APPLY không cùng thắng; APPLIED bị chặn ở trên.
                        renewal.cancel(actor.membershipId(), request.reason().trim(), Instant.now());
                        renewals.flush();
                        // Hủy thư xếp hàng/correction nằm cùng transaction
                        // outbox; lỗi gửi thư không gate cancellation.
                        notifications.withdrawSourceOutcome(
                                com.posadvance.platform.notification.api.NotificationApi.SourceKind.WORKING_RENEWAL,
                                renewal.getRenewalId());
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
                        var saved = renewals.saveAndFlush(renewal);
                        writeHistory(work, saved, actor.membershipId(), actor, "RENEWAL_CANCEL",
                                before, request.reason().trim());
                        return view(saved);
                    }
                    if (renewal.getStatus() != DRAFT)
                        throw conflict();
                    validateRenewable(work, member);
                    validateTerm(work, renewal.getWorkingStart(), renewal.getWorkingEnd());
                    if (!Objects.equals(renewal.getRoleId(), work.getRoleId())) throw conflict();
                    renewal.submit(hash(renewal), Instant.now());
                    var saved = renewals.saveAndFlush(renewal);
                    writeHistory(work, saved, actor.membershipId(), actor, "RENEWAL_SUBMIT",
                            before, request.reason());
                    return view(saved);
                });
    }

    @Transactional
    public RenewalResponse returnUnsignedToDraft(String id, RenewalDecisionRequest request) {
        return returnUnsignedToDraft(id, request, null, null);
    }

    @Transactional
    public RenewalResponse returnUnsignedToDraft(String id, RenewalDecisionRequest request,
            String contextType, String contextId) {
        var observed = source(find(id));
        return writer.withTarget(observed.getMemberId(), observed.getWorkingScope(), observed.getWorkingSpaceId(),
                MANAGE_PERMISSIONS,
                (actor, member) -> {
                    requireContextContains(actor, contextType, contextId, observed);
                    var work = writer.lockWorking(observed.getWorkingId(), member.membershipId());
                    requireBranchManager(actor, work);
                    var renewal = lock(id);
                    requireCreator(renewal, work, actor);
                    if (renewal.getStatus() != PENDING_SIGNATURE
                            || !Objects.equals(request.version(), renewal.getVersion())
                            || request.reason() == null || request.reason().isBlank())
                        throw conflict();
                    String before = snapshot(renewal, actor);
                    renewal.returnUnsignedToDraft(actor.membershipId(), request.reason(), Instant.now());
                    var saved = renewals.saveAndFlush(renewal);
                    writeHistory(work, saved, actor.membershipId(), actor, "RENEWAL_RETURN_TO_DRAFT",
                            before, request.reason());
                    return view(saved);
                });
    }

    /**
     * Member tự ký/từ chối đơn của chính mình: không yêu cầu
     * MEMBERSHIP_DIRECTORY hay quyền quản lý, không ai ký thay, đơn của
     * người khác trả 404 như không tồn tại.
     */
    @Transactional
    public RenewalResponse respond(String id, RenewalDecisionRequest request, boolean reject) {
        String memberId = ownMember();
        var observed = renewals.findById(id).orElseThrow(this::notFound);
        if (!memberId.equals(observed.getMemberId()))
            throw notFound();
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        return identities.withinUsers(List.of(subject), () -> {
            var work = source(observed);
            var branch = writer.findBranch(work, true);
            writer.lockBranch(branch);
            if (!branch.equals(writer.findBranch(work, true)))
                throw denied();
            var member = members.lockMember(memberId, subject).orElseThrow(this::denied);
            entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
            requireMemberRenewable(member);
            var lockedWork = writer.lockWorking(observed.getWorkingId(), memberId);
            var renewal = lock(id);
            if (!memberId.equals(renewal.getMemberId()) || renewal.getStatus() != PENDING_SIGNATURE
                    || !Objects.equals(request.version(), renewal.getVersion()))
                throw conflict();
            String before = snapshot(renewal, null);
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
            var saved = renewals.saveAndFlush(renewal);
            writeHistory(lockedWork, saved, memberId, null,
                    reject ? "RENEWAL_MEMBER_REJECT" : "RENEWAL_SIGN", before, request.reason());
            return view(saved);
        });
    }

    void validateForApproval(MemberWorkingRenewal renewal, CurrentActorContext requester, String contentHash) {
        var work = source(renewal);
        requireBranchManager(requester, work);
        requireCreator(renewal, work, requester);
        validateRenewable(work, members.findById(work.getMemberId()).orElseThrow(this::denied));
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

    /**
     * Quản lý trong nhánh duyệt/từ chối trực tiếp sau khi member đã ký:
     * người lập không tự duyệt trừ DEC-03, không duyệt chéo nhánh, kiểm tra
     * expectedVersion + contentHash của đúng revision đã ký.
     */
    @Transactional
    public RenewalResponse decideByManager(String id, RenewalDecisionRequest request, boolean approve,
            String contextType, String contextId) {
        var observedRenewal = find(id);
        var observed = source(observedRenewal);
        return writer.withTarget(observed.getMemberId(), observed.getWorkingScope(),
                observed.getWorkingSpaceId(), MANAGE_PERMISSIONS,
                (actor, member) -> {
                    requireContextContains(actor, contextType, contextId, observed);
                    roles.lockRenewalRole(observed.getRoleId(), member.membershipId(),
                            observed.getWorkingScope(), observed.getWorkingSpaceId());
                    var work = writer.lockWorking(observed.getWorkingId(), member.membershipId());
                    requireBranchManager(actor, work);
                    var renewal = lock(id);
                    if (!work.getWorkingId().equals(renewal.getWorkingId())) throw denied();
                    if (renewal.getStatus() != PENDING_APPROVAL
                            || !Objects.equals(request.version(), renewal.getVersion()))
                        throw conflict();
                    requireSigned(renewal, request.contentHash());
                    if (!Objects.equals(renewal.getRoleId(), work.getRoleId())) throw conflict();
                    boolean creator = actor.membershipId().equals(renewal.getCreatedBy());
                    if (approve) {
                        validateRenewable(work, member);
                        if (creator && !allowsCreatorReview(renewal, actor)) {
                            throw new BusinessException(
                                    "Người lập đơn không tự duyệt; cần quản lý khác trong nhánh duyệt.",
                                    HttpStatus.FORBIDDEN, "RENEWAL_SELF_APPROVAL_DENIED");
                        }
                        if (!creator && !eligibleReviewer(renewal, actor)) throw denied();
                    } else {
                        if (creator) throw denied();
                        if (request.reason() == null || request.reason().isBlank()) throw conflict();
                    }
                    String before = snapshot(renewal, actor);
                    renewal.decide(approve ? APPROVED : REJECTED, actor.membershipId(),
                            request.reason(), Instant.now());
                    var saved = renewals.saveAndFlush(renewal);
                    writeHistory(work, saved, actor.membershipId(), actor,
                            approve ? "RENEWAL_APPROVE" : "RENEWAL_MANAGER_REJECT",
                            before, request.reason());
                    return view(saved);
                });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public RenewalResponse applyDecision(String id, String signedHash, CurrentActorContext requester,
            CurrentActorContext reviewer, String reason) {
        var renewal = lock(id);
        validateForApproval(renewal, requester, signedHash);
        if ((!eligibleReviewer(renewal, reviewer) && !allowsCreatorReview(renewal, reviewer))
                || !anyAllowed(reviewer, MANAGE_PERMISSIONS))
            throw denied();
        var work = source(renewal);
        String before = snapshot(renewal, reviewer);
        renewal.decide(APPROVED, reviewer.membershipId(), reason, Instant.now());
        var saved = renewals.saveAndFlush(renewal);
        writeHistory(work, saved, reviewer.membershipId(), reviewer, "RENEWAL_APPROVE", before, reason);
        return view(saved);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void rejectFromWorkflow(String id, String signedHash, String reviewerId, String reason) {
        var renewal = lock(id);
        if (renewal.getStatus() != PENDING_APPROVAL)
            return;
        requireSigned(renewal, signedHash);
        String before = snapshot(renewal, null);
        renewal.decide(REJECTED, reviewerId, reason, Instant.now());
        var saved = renewals.saveAndFlush(renewal);
        writeHistory(source(saved), saved, reviewerId, null, "RENEWAL_MANAGER_REJECT", before, reason);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void returnFromWorkflow(String id, String signedHash, String reviewerId, String reason) {
        var previous = lock(id);
        if (previous.getStatus() != PENDING_APPROVAL)
            return;
        requireSigned(previous, signedHash);
        String before = snapshot(previous, null);
        previous.decide(REJECTED, reviewerId, reason, Instant.now());
        renewals.saveAndFlush(previous);
        writeHistory(source(previous), previous, reviewerId, null, "RENEWAL_RETURN_CORRECTION",
                before, reason);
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
            // Khóa role trước working/renewal theo thứ tự toàn cục.
            roles.lockRoleForScheduledActivation(observed.getRoleId(), observed.getWorkingScope(),
                    branch.merchantId(), branch.groupId());
            var oldWork = writer.lockWorking(source.getWorkingId(), member.membershipId());
            var renewal = lock(id);
            if (renewal.getStatus() != APPROVED)
                return null;
            requireSigned(renewal, renewal.getContentHash());
            validateTerm(oldWork, renewal.getWorkingStart(), renewal.getWorkingEnd());
            if (!Objects.equals(oldWork.getTimeZoneId(), renewal.getTimeZoneId())
                    || !Objects.equals(oldWork.getRoleId(), renewal.getRoleId()))
                throw conflict();
            LocalDate today = asOf.atZone(ZoneId.of(renewal.getTimeZoneId())).toLocalDate();
            if (today.isBefore(renewal.getWorkingStart()) || !today.isBefore(renewal.getWorkingEnd()))
                return null;
            // Kỳ cũ bị terminate chủ động sau khi duyệt thì không áp dụng;
            // quản lý hủy đơn APPROVED chưa APPLIED theo DEC-04.
            if ("INACTIVE".equals(oldWork.getWorkingStatus())
                    && !"EXPIRE".equals(latestHistoryAction(oldWork.getWorkingId())))
                throw conflict();
            if (workings.existsByMemberIdAndCreatedAtAfter(member.membershipId(), oldWork.getCreatedAt()))
                throw conflict();
            if (workings.findByMemberIdAndWorkingStatusIn(member.membershipId(), List.of("PENDING", "WORKING"))
                    .stream().anyMatch(work -> !oldWork.getWorkingId().equals(work.getWorkingId())
                            && !"INACTIVE".equals(WorkingTermPolicy.effectiveStatus(
                                    work.getWorkingStatus(), work.getWorkingStart(), work.getWorkingEnd(),
                                    WorkingTermPolicy.todayIn(work.getTimeZoneId())))))
                throw conflict();
            requireMemberRenewable(member);
            String system = "SYSTEM_WORKING_SCHEDULER";
            if (!"INACTIVE".equals(oldWork.getWorkingStatus())) {
                String before = writer.snapshot(oldWork, member);
                oldWork.changeStatus("INACTIVE", system);
                entityManager.flush();
                writer.writeHistory(oldWork, member, branch, system, "RENEW_CLOSE", before, id);
            }
            // Kỳ mới riêng, bắt đầu hôm nay khi áp dụng: khoảng trống sau
            // khi kỳ cũ hết hạn không được hồi tố quyền.
            var next = workings.save(MemberWorkingContext.builder()
                    .memberId(member.membershipId()).memberType("STAFF").workingScope(oldWork.getWorkingScope())
                    .workingSpaceId(oldWork.getWorkingSpaceId()).invitationDomain(oldWork.getInvitationDomain())
                    .roleId(renewal.getRoleId()).workingStart(today).workingEnd(renewal.getWorkingEnd())
                    .timeZoneId(renewal.getTimeZoneId()).workingStatus("WORKING").createdBy(system).build());
            member.status("ACTIVE").statusReason(null).statusOrigin(null);
            entityManager.flush();
            writer.writeHistory(next, member, branch, system, "RENEW_OPEN", null, id);
            String beforeRenewal = snapshot(renewal, null);
            renewal.apply(next.getWorkingId(), asOf);
            renewals.saveAndFlush(renewal);
            writeHistory(oldWork, renewal, system, null, "RENEWAL_APPLY", beforeRenewal, id);
            writer.reconcileNativeStore(next, member);
            // Quyền hiệu lực đổi sang kỳ mới: REFRESH phiên cùng transaction,
            // không REVOKE để không đá phiên System của cùng người.
            writer.enqueueSessionRefresh(member, "RENEWAL_APPLY", next.getWorkingId());
            return null;
        });
    }

    @Transactional(readOnly = true)
    public Page<RenewalResponse> own(Pageable pageable) {
        String memberId = ownMember();
        requireOwnReadAccess(memberId);
        return renewals.findByMemberIdOrderByCreatedAtDesc(memberId, pageable).map(this::view);
    }

    /** Chi tiết revision cho chính member, không cần quyền danh bạ. */
    @Transactional(readOnly = true)
    public RenewalResponse ownDetail(String id) {
        String memberId = ownMember();
        var renewal = renewals.findById(id).orElseThrow(this::notFound);
        if (!memberId.equals(renewal.getMemberId())) throw notFound();
        requireOwnReadAccess(memberId);
        if (LIVE_STATUSES.contains(renewal.getStatus())) {
            writer.findBranch(source(renewal), true);
        }
        return view(renewal);
    }

    @Transactional(readOnly = true)
    public Page<RenewalResponse> managed(Pageable pageable) {
        return managed(pageable, null, null, null);
    }

    /**
     * Danh sách đơn quản lý được theo WorkingContext: GROUP thấy cả cây
     * con trong Group, MERCHANT thấy Merchant + Store, STORE chỉ chính
     * Store; lọc trạng thái tùy chọn trước phân trang.
     */
    @Transactional(readOnly = true)
    public Page<RenewalResponse> managed(Pageable pageable, String contextType, String contextId,
            String status) {
        var actor = actors.current();
        if (actor == null || !anyAllowed(actor, READ_PERMISSIONS)
                || "SYSTEM".equals(actor.membershipScope()))
            throw denied();
        var context = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        java.util.Set<String> scoped = new java.util.HashSet<>();
        switch (context.contextType()) {
            case "GROUP" -> {
                scoped.add(context.groupId());
                for (String merchantId : branches.findActiveMerchantIdsInGroup(context.groupId())) {
                    scoped.add(merchantId);
                    scoped.addAll(branches.findActiveStoreIdsInMerchant(merchantId));
                }
            }
            case "MERCHANT" -> {
                scoped.add(context.merchantId());
                scoped.addAll(branches.findActiveStoreIdsInMerchant(context.merchantId()));
            }
            case "STORE" -> scoped.add(context.storeId());
            default -> throw denied();
        }
        scoped.remove(null);
        if (scoped.isEmpty()) return Page.empty(pageable);
        WorkingRenewalStatus parsed = null;
        if (status != null && !status.isBlank()) {
            try {
                parsed = WorkingRenewalStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                throw new BusinessException("RENEWAL_STATUS_INVALID", HttpStatus.BAD_REQUEST);
            }
        }
        var page = parsed == null
                ? renewals.findByWorkingSpaceIdInAndMemberIdNotOrderByCreatedAtDescRenewalIdDesc(
                        scoped, actor.membershipId(), pageable)
                : renewals.findByWorkingSpaceIdInAndMemberIdNotAndStatusOrderByCreatedAtDescRenewalIdDesc(
                        scoped, actor.membershipId(), parsed, pageable);
        return page.map(this::view);
    }

    @Transactional(readOnly = true)
    public RenewalResponse detail(String id) {
        return detail(id, null, null);
    }

    @Transactional(readOnly = true)
    public RenewalResponse detail(String id, String contextType, String contextId) {
        var renewal = find(id);
        var actor = actors.current();
        var work = source(renewal);
        // Quản lý trong nhánh xem theo quyền đọc thật; chính member xem
        // qua đường tự phục vụ không cần quyền danh bạ.
        if (actor != null && branchManager(actor, work) && anyAllowed(actor, READ_PERMISSIONS)) {
            requireContextContains(actor, contextType, contextId, work);
            return view(renewal);
        }
        return ownDetail(id);
    }

    private void requireOwnReadAccess(String memberId) {
        var member = members.findById(memberId).orElseThrow(this::notFound);
        boolean active = "ACTIVE".equals(member.status());
        boolean workEnded = "INACTIVE".equals(member.status())
                && "WORK_ENDED".equals(member.statusReason())
                && !"ADMIN_LOCK".equals(member.statusOrigin());
        if (!active && !workEnded) throw denied();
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
                row.getCancelledBy(), row.getCancellationReason(), row.getCancelledAt(),
                row.getCreatedBy(), createdByMe(row));
    }

    /** Actor hiện tại có phải người lập đơn không; không có actor thì false. */
    private boolean createdByMe(MemberWorkingRenewal row) {
        try {
            var actor = actors.current();
            return actor != null && actor.membershipId() != null
                    && actor.membershipId().equals(row.getCreatedBy());
        } catch (RuntimeException ex) {
            return false;
        }
    }
}
