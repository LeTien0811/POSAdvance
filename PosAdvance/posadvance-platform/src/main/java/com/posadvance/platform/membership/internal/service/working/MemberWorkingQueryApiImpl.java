package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.working.MemberWorkingQueryApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.api.working.WorkingHistoryView;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingHistoryRepository;
import java.util.List;
import java.util.Optional;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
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
    private final CurrentActorContextProvider actors;
    private final WorkspaceAccessApi workspaces;
    private final AuthorizationApi authorization;

    private BusinessException denied() {
        return new BusinessException("WORKING_ACCESS_DENIED", HttpStatus.FORBIDDEN);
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
}
