package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.working.MemberWorkingQueryApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.api.working.WorkingHistoryView;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import com.posadvance.platform.membership.internal.entity.MemberWorkingRenewal;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingHistoryRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingRenewalRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberWorkingQueryApiImpl implements MemberWorkingQueryApi {
    private final MemberContextRepository members;
    private final MemberWorkingContextRepository workings;
    private final MemberWorkingHistoryRepository histories;
    private final MemberWorkingRenewalRepository renewals;
    private final CurrentActorContextProvider actors;
    private final WorkspaceAccessApi workspaces;
    private final AuthorizationApi authorization;
    private final OrganizationBranchApi branches;
    private final GroupQueryApi groups;
    private final MerchantQueryApi merchants;
    private final StoreQueryApi stores;
    private final BusinessRoleQueryApi roles;
    private final ScopedPermissionApi permissions;

    /**
     * Đơn gia hạn còn sống (commit 3): APPLIED/REJECTED/CANCELLED là
     * terminal nên không chặn gia hạn kỳ mới sau khi đơn cũ đã áp dụng;
     * khớp partial unique index V5_136.
     */
    static final List<WorkingRenewalStatus> LIVE_RENEWAL_STATUSES = List.of(
            WorkingRenewalStatus.DRAFT, WorkingRenewalStatus.PENDING_SIGNATURE,
            WorkingRenewalStatus.PENDING_APPROVAL, WorkingRenewalStatus.APPROVED);

    private BusinessException denied() {
        return new BusinessException("WORKING_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private BusinessException notFound() {
        // Kỳ ngoài WorkingContext và kỳ không tồn tại dùng chung một lỗi
        // để không lộ sự tồn tại của nhân viên nhánh khác.
        return new BusinessException("Không tìm thấy kỳ làm việc trong phạm vi làm việc hiện tại.",
                HttpStatus.NOT_FOUND, "WORKING_NOT_FOUND");
    }

    private String ownMemberId() {
        SecurityUtils.requireVerifiedEmail();
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        return members.findBySubject(subject).orElseThrow(this::denied).membershipId();
    }

    private WorkingContextView view(MemberWorkingContext work) {
        return new WorkingContextView(work.getWorkingId(), work.getMemberId(), work.getWorkingSpaceId(),
                work.getWorkingScope(), work.getMemberType(), work.getRoleId(), work.getWorkingStart(),
                work.getWorkingEnd(), work.getTimeZoneId(), work.getWorkingStatus(), work.getVersion());
    }

    private WorkingHistoryView view(MemberWorkingHistory history) {
        return new WorkingHistoryView(history.getHistoryId(), history.getWorkingId(), history.getWorkingScope(),
                history.getWorkingSpaceId(), history.getAction(), history.getBeforeSnapshot(), history.getAfterSnapshot(),
                history.getChangedBy(), history.getChangedAt(), history.getReason());
    }

    @Override
    public Optional<WorkingContextView> ownCurrentWorking() {
        List<MemberWorkingContext> current = workings.findByMemberIdAndWorkingStatusIn(ownMemberId(),
                List.of("PENDING", "WORKING"));
        if (current.size() > 1) throw new BusinessException("WORKING_CONFLICT", HttpStatus.CONFLICT);
        return current.isEmpty() ? Optional.empty() : Optional.of(view(current.getFirst()));
    }

    @Override
    public Page<WorkingHistoryView> ownHistory(Pageable page) {
        return histories.findByMemberIdOrderByChangedAtDesc(ownMemberId(), page).map(this::view);
    }

    private void requirePlace(String scope, String spaceId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || actor.subject() == null || (actor.merchantId() == null && actor.groupId() == null)
                || spaceId == null) throw denied();
        var decision = authorization.author("MEMBERSHIP_DIRECTORY", "MEMBERSHIP", null, actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !actor.membershipId().equals(decision.membershipId())
                || !Objects.equals(actor.merchantId(), decision.merchantId())) throw denied();
        if ("GROUP".equals(scope)) {
            if (!"GROUP".equals(actor.membershipScope()) || !spaceId.equals(actor.groupId())) throw denied();
        } else if ("MERCHANT".equals(scope)) {
            workspaces.requireMerchant(actor, spaceId, true);
        } else if ("STORE".equals(scope)) {
            if (!workspaces.canViewStore(actor, spaceId)) throw denied();
        } else {
            throw denied();
        }
    }

    @Override
    public Page<WorkingContextView> findByPlace(String scope, String spaceId, Pageable page) {
        requirePlace(scope, spaceId);
        return workings.findByWorkingScopeAndWorkingSpaceId(scope, spaceId, page).map(this::view);
    }

    private DirectoryEntry directoryEntry(MemberWorkingContext work) {
        if ("INACTIVE".equals(work.getWorkingStatus())) return new DirectoryEntry(view(work), null, null, null);
        var member = members.findById(work.getMemberId()).orElseThrow(this::denied);
        return new DirectoryEntry(view(work), member.status(), member.statusReason(), member.fullName());
    }

    @Override
    public DirectoryEntry memberDetail(String workingId) {
        var work = workings.findByWorkingId(workingId).orElseThrow(this::denied);
        requirePlace(work.getWorkingScope(), work.getWorkingSpaceId());
        return directoryEntry(work);
    }

    @Override
    public Page<DirectoryEntry> directory(String scope, String spaceId, String memberId, String keyword, Pageable page) {
        requirePlace(scope, spaceId);
        String normalized = keyword == null || keyword.isBlank() ? null : keyword.trim().toLowerCase(java.util.Locale.ROOT);
        if (normalized != null && normalized.length() > 200) {
            throw new BusinessException("MEMBER_SEARCH_TOO_LONG", HttpStatus.BAD_REQUEST);
        }
        return workings.searchCurrentDirectory(scope, spaceId, memberId, normalized, page).map(this::directoryEntry);
    }

    @Override
    public Page<WorkingHistoryView> managedHistory(String scope, String spaceId, Pageable page) {
        requirePlace(scope, spaceId);
        return histories.findByWorkingScopeAndWorkingSpaceIdOrderByChangedAtDesc(scope, spaceId, page).map(this::view);
    }

    // ------------------------------------------------------------------
    // Danh bạ kỳ làm việc theo WorkingContext (commit 2)
    // ------------------------------------------------------------------

    /** Ngữ cảnh đã xác thực kèm cây tổ chức con được phép xem. */
    private record ContextScope(CurrentActorContext actor, WorkspaceContextHeaders.ResolvedContext context,
            Set<String> scopedSpaceIds) {
    }

    private boolean anyAllowed(CurrentActorContext actor, String... codes) {
        for (String code : codes) {
            if (permissions.allowed(actor, code)) return true;
        }
        return false;
    }

    /**
     * Phân giải WorkingContext từ header và mở rộng cây con qua module sở
     * hữu tổ chức: GROUP gồm chính Group, Merchant ACTIVE trong Group và
     * Store ACTIVE của các Merchant đó; MERCHANT gồm chính Merchant và
     * Store thuộc Merchant; STORE chỉ chính Store. Quyền xem danh bạ đối
     * chiếu mã thật đã seed (STAFF_READ/MEMBER_READ/MEMBERSHIP_DIRECTORY),
     * MEMBER_MANAGE/STAFF_MANAGE bao hàm quyền xem.
     */
    private ContextScope resolveContext(String contextType, String contextId) {
        CurrentActorContext actor = actors.current();
        if (actor == null || "SYSTEM".equals(actor.membershipScope())) throw denied();
        var context = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        if ("SYSTEM".equals(context.contextType())) throw denied();
        if (!anyAllowed(actor, "STAFF_READ", "MEMBER_READ", "MEMBERSHIP_DIRECTORY",
                "STAFF_MANAGE", "MEMBER_MANAGE")) {
            throw new BusinessException("Bạn không có quyền xem danh bạ nhân viên tại phạm vi này.",
                    HttpStatus.FORBIDDEN, "WORKING_DIRECTORY_DENIED");
        }
        Set<String> scoped = new HashSet<>();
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
        return new ContextScope(actor, context, scoped);
    }

    @Override
    public Page<WorkingDirectoryEntry> contextDirectory(String contextType, String contextId, String level,
            String childSpaceId, String keyword, String status, Pageable page) {
        ContextScope scope = resolveContext(contextType, contextId);
        String normalizedLevel = normalizeLevel(level, scope.context().contextType());
        String normalizedChild = childSpaceId == null || childSpaceId.isBlank() ? null : childSpaceId.trim();
        if (normalizedChild != null && !scope.scopedSpaceIds().contains(normalizedChild)) throw notFound();
        String normalizedStatus = normalizeStatus(status);
        String normalizedKeyword = keyword == null || keyword.isBlank() ? null
                : keyword.trim().toLowerCase(java.util.Locale.ROOT);
        if (normalizedKeyword != null && normalizedKeyword.length() > 200) {
            throw new BusinessException("MEMBER_SEARCH_TOO_LONG", HttpStatus.BAD_REQUEST);
        }
        if (scope.scopedSpaceIds().isEmpty()) return Page.empty(page);
        Page<Object[]> rows = workings.searchContextDirectory(scope.scopedSpaceIds(), normalizedLevel,
                normalizedChild, normalizedKeyword, normalizedStatus, page);
        List<WorkingDirectoryEntry> entries = buildEntries(scope, rows.getContent());
        return new PageImpl<>(entries, page, rows.getTotalElements());
    }

    private String normalizeLevel(String level, String contextType) {
        if (level == null || level.isBlank() || "ALL".equalsIgnoreCase(level.trim())) return null;
        String normalized = level.trim().toUpperCase(java.util.Locale.ROOT);
        if (!Set.of("GROUP", "MERCHANT", "STORE").contains(normalized)) {
            throw new BusinessException("MEMBER_LEVEL_INVALID", HttpStatus.BAD_REQUEST);
        }
        // Lọc cấp cao hơn context (vd STORE lọc GROUP) không có dữ liệu
        // hợp lệ; trả rỗng qua cấp không khớp thay vì lộ nhánh cha.
        if (WorkingTermPolicy.scopeRank(normalized) > WorkingTermPolicy.scopeRank(contextType)) {
            return "NONE";
        }
        return normalized;
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim())) return null;
        String normalized = status.trim().toUpperCase(java.util.Locale.ROOT);
        if (!Set.of("PENDING", "WORKING", "INACTIVE").contains(normalized)) {
            throw new BusinessException("WORKING_STATUS_INVALID", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    @Override
    public WorkingDetail contextDetail(String contextType, String contextId, String workingId) {
        ContextScope scope = resolveContext(contextType, contextId);
        MemberWorkingContext work = requireWorkInContext(scope, workingId);
        Membership member = members.findById(work.getMemberId()).orElseThrow(this::notFound);
        WorkingDirectoryEntry entry = buildEntries(scope, List.<Object[]>of(new Object[] { work, member })).getFirst();
        List<WorkingHistoryView> history = histories
                .findByWorkingIdOrderByChangedAtDesc(workingId, PageRequest.of(0, 50))
                .map(this::view).getContent();
        LiveRenewalView liveRenewal = renewals
                .findFirstByWorkingIdAndStatusInOrderByCreatedAtDesc(workingId, LIVE_RENEWAL_STATUSES)
                .map(this::view).orElse(null);
        return new WorkingDetail(entry, history, liveRenewal);
    }

    private LiveRenewalView view(MemberWorkingRenewal renewal) {
        return new LiveRenewalView(renewal.getRenewalId(), renewal.getStatus().name(), renewal.getRoleId(),
                renewal.getWorkingStart(), renewal.getWorkingEnd(), renewal.getTimeZoneId(),
                renewal.getCreatedBy(), renewal.getVersion());
    }

    @Override
    public List<RoleCandidateView> roleCandidates(String contextType, String contextId, String workingId) {
        ContextScope scope = resolveContext(contextType, contextId);
        MemberWorkingContext work = requireWorkInContext(scope, workingId);
        if (!permissions.allowed(scope.actor(), "ROLE_ASSIGN")) {
            throw new BusinessException("Bạn không có quyền gán vai trò tại phạm vi này.",
                    HttpStatus.FORBIDDEN, "ROLE_ASSIGN_DENIED");
        }
        // Tái dùng candidates Phương án A của facade mời commit 1 cho đúng
        // tổ chức đích của kỳ; role riêng Store/Merchant anh em không xuất
        // hiện hoặc bị đánh dấu không gán được kèm lý do.
        return roles.invitationCandidates(scope.actor(), work.getWorkingScope(), work.getWorkingSpaceId())
                .stream()
                .map(candidate -> new RoleCandidateView(candidate.roleId(), candidate.name(),
                        candidate.roleScope(), candidate.version(), candidate.assignable(),
                        candidate.disabledReason()))
                .toList();
    }

    private MemberWorkingContext requireWorkInContext(ContextScope scope, String workingId) {
        if (workingId == null || workingId.isBlank()) throw notFound();
        MemberWorkingContext work = workings.findByWorkingId(workingId.trim()).orElseThrow(this::notFound);
        if (!scope.scopedSpaceIds().contains(work.getWorkingSpaceId())) throw notFound();
        return work;
    }

    /**
     * Dựng dòng danh bạ cho một trang: batch-fetch tên tổ chức, tóm tắt
     * role và đơn gia hạn đang sống, guard danh sách rỗng trước mọi IN ().
     * Cờ thao tác tính một lần theo quyền thật của actor tại context.
     */
    private List<WorkingDirectoryEntry> buildEntries(ContextScope scope, List<Object[]> rows) {
        if (rows.isEmpty()) return List.of();
        Set<String> groupIds = new HashSet<>();
        Set<String> merchantIds = new HashSet<>();
        Set<String> storeIds = new HashSet<>();
        Set<String> roleIds = new HashSet<>();
        List<String> workingIds = new ArrayList<>();
        for (Object[] row : rows) {
            MemberWorkingContext work = (MemberWorkingContext) row[0];
            switch (work.getWorkingScope()) {
                case "GROUP" -> groupIds.add(work.getWorkingSpaceId());
                case "MERCHANT" -> merchantIds.add(work.getWorkingSpaceId());
                case "STORE" -> storeIds.add(work.getWorkingSpaceId());
                default -> {
                }
            }
            if (work.getRoleId() != null) roleIds.add(work.getRoleId());
            workingIds.add(work.getWorkingId());
        }
        Map<String, String> organizationNames = new HashMap<>();
        if (!groupIds.isEmpty()) {
            groups.findByIds(groupIds).forEach(group -> organizationNames.put(group.groupId(), group.name()));
        }
        if (!merchantIds.isEmpty()) {
            merchants.findByIds(merchantIds).forEach((id, merchant) ->
                    organizationNames.put(id, merchant.displayName()));
        }
        if (!storeIds.isEmpty()) {
            stores.findStoresByIds(storeIds).forEach((id, store) ->
                    organizationNames.put(id, store.storeName()));
        }
        Map<String, BusinessRoleQueryApi.RoleDirectorySummary> roleSummaries = roleIds.isEmpty()
                ? Map.of() : roles.findSummariesByIds(roleIds);
        Set<String> liveRenewalWorkingIds = workingIds.isEmpty() ? Set.of()
                : new HashSet<>(renewals.findWorkingIdsWithLiveRenewal(workingIds, LIVE_RENEWAL_STATUSES));
        // Bằng chứng hết hạn tự nhiên để canRenew cho kỳ vừa EXPIRE; kỳ
        // terminate chủ động không có dòng EXPIRE nên không được gia hạn.
        Set<String> expiredWorkingIds = workingIds.isEmpty() ? Set.of()
                : new HashSet<>(histories.findWorkingIdsWithExpire(workingIds));

        CurrentActorContext actor = scope.actor();
        boolean canManage = anyAllowed(actor, "STAFF_MANAGE", "MEMBER_MANAGE");
        boolean canAssignRole = permissions.allowed(actor, "ROLE_ASSIGN");
        int actorRank = WorkingTermPolicy.scopeRank(actor.membershipScope());

        List<WorkingDirectoryEntry> entries = new ArrayList<>();
        for (Object[] row : rows) {
            MemberWorkingContext work = (MemberWorkingContext) row[0];
            Membership member = (Membership) row[1];
            entries.add(buildEntry(scope, work, member, organizationNames,
                    roleSummaries.get(work.getRoleId()),
                    liveRenewalWorkingIds.contains(work.getWorkingId()),
                    expiredWorkingIds.contains(work.getWorkingId()),
                    canManage, canAssignRole, actorRank));
        }
        return entries;
    }

    private WorkingDirectoryEntry buildEntry(ContextScope scope, MemberWorkingContext work, Membership member,
            Map<String, String> organizationNames, BusinessRoleQueryApi.RoleDirectorySummary role,
            boolean hasLiveRenewal, boolean naturallyExpired,
            boolean canManage, boolean canAssignRole, int actorRank) {
        LocalDate today = WorkingTermPolicy.todayIn(work.getTimeZoneId());
        String effective = WorkingTermPolicy.effectiveStatus(work.getWorkingStatus(), work.getWorkingStart(),
                work.getWorkingEnd(), today);
        boolean overdue = WorkingTermPolicy.overdue(work.getWorkingStatus(), work.getWorkingEnd(), today);
        boolean self = scope.actor().membershipId().equals(work.getMemberId());
        boolean ownerTarget = "OWNER".equals(work.getMemberType())
                || (role != null && WorkingTermPolicy.isProtectedRoleCode(role.code()));
        boolean superior = WorkingTermPolicy.scopeRank(work.getWorkingScope()) > actorRank;
        boolean activePeriod = !"INACTIVE".equals(effective);
        boolean memberActive = "ACTIVE".equals(member.status());
        boolean managerSuspended = "INACTIVE".equals(member.status())
                && "MANAGER_SUSPENSION".equals(member.statusReason())
                && !"ADMIN_LOCK".equals(member.statusOrigin());

        // Lý do vô hiệu hóa ưu tiên theo rào cứng nhất; FE chỉ hiển thị.
        String disabledReason = null;
        if (self) disabledReason = "Không tự thao tác trên kỳ làm việc của chính mình.";
        else if (ownerTarget) disabledReason = "Không thao tác trên kỳ của Owner hoặc quản trị hệ thống.";
        else if (superior) disabledReason = "Kỳ thuộc cấp tổ chức cao hơn phạm vi của bạn.";
        else if (!activePeriod) disabledReason = "Kỳ làm việc đã kết thúc.";
        else if (!canManage && !canAssignRole) disabledReason = "Bạn không có quyền quản lý nhân viên tại phạm vi này.";

        boolean manageable = disabledReason == null && canManage;
        boolean editable = manageable;
        // Gia hạn (commit 3): kỳ WORKING hiệu lực có workingEnd, hoặc vừa
        // hết hạn tự nhiên EXPIRE (kể cả scheduler chưa chạy, kỳ còn lưu
        // WORKING nhưng đã qua workingEnd). Kỳ Không thời hạn, kỳ PENDING
        // chưa bắt đầu và kỳ terminate chủ động không gia hạn được; rào
        // self/Owner/cấp trên và quyền quản lý vẫn áp như mutation khác.
        boolean renewableTerm = work.getWorkingEnd() != null && !hasLiveRenewal
                && ("WORKING".equals(effective)
                        || ("INACTIVE".equals(effective) && !today.isBefore(work.getWorkingEnd())
                                && (overdue || naturallyExpired)));
        boolean memberRenewable = memberActive
                || ("INACTIVE".equals(member.status()) && "WORK_ENDED".equals(member.statusReason())
                        && !"ADMIN_LOCK".equals(member.statusOrigin()));
        boolean canRenew = canManage && !self && !ownerTarget && !superior && renewableTerm
                && memberRenewable;
        boolean canSuspend = manageable && memberActive;
        boolean canActivateMember = manageable && managerSuspended && "WORKING".equals(effective);
        boolean canTerminate = manageable;
        boolean canChangeRole = disabledReason == null && canAssignRole && memberActive;
        String displayName = member.fullName();
        if (displayName == null || displayName.isBlank()) {
            displayName = ((member.firstName() == null ? "" : member.firstName()) + " "
                    + (member.lastName() == null ? "" : member.lastName())).trim();
        }
        return new WorkingDirectoryEntry(
                work.getWorkingId(), work.getMemberId(), displayName, member.email(), member.phone(),
                work.getWorkingScope(), work.getWorkingSpaceId(),
                organizationNames.get(work.getWorkingSpaceId()), work.getMemberType(),
                work.getRoleId(), role == null ? null : role.name(), role == null ? null : role.code(),
                role == null ? null : role.roleScope(),
                work.getWorkingStart(), work.getWorkingEnd(),
                work.getWorkingEnd() == null ? "Không thời hạn" : work.getWorkingEnd().toString(),
                work.getTimeZoneId(), work.getWorkingStatus(), effective,
                WorkingTermPolicy.effectiveStatusLabel(effective), overdue,
                member.status(), member.statusReason(), member.statusOrigin(), member.suspendedUntil(),
                WorkingTermPolicy.membershipBadgeLabel(member.status(), member.statusReason(),
                        member.statusOrigin()),
                work.getVersion(), editable, canRenew, canSuspend, canActivateMember, canTerminate,
                canChangeRole, disabledReason);
    }
}
