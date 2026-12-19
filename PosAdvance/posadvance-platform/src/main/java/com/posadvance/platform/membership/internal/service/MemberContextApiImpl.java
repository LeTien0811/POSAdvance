package com.posadvance.platform.membership.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.ApprovedExecutionActorApi;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.dto.MemberWorkingSpaceDto;
import com.posadvance.platform.membership.internal.accountstatus.AccountStatusGuard;
import com.posadvance.platform.membership.internal.accountstatus.SuspensionExpiryService;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.enums.AccountStatus;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.service.term.WorkTermDates;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberContextApiImpl implements MemberContextApi {
    private final MemberContextRepository repository;
    private final MemberWorkingContextRepository workingContexts;
    private final GroupQueryApi groups;
    private final OrganizationBranchApi branches;
    private final MerchantQueryApi merchants;
    private final MerchantStoreAssignmentApi bindings;
    private final StoreQueryApi stores;
    private final EntityManager entityManager;
    private final ObjectProvider<ApprovedExecutionActorApi> approvedActors;
    private final SuspensionExpiryService suspensionExpiry;

    @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}")
    private String memberIssuer;

    private Jwt requireMemberJwt() {
        SecurityUtils.requireVerifiedEmail();
        var jwt = SecurityUtils.requireAuthenticatedJwt();
        if (jwt.getIssuer() == null || !memberIssuer.equals(jwt.getIssuer().toString()))
            throw denied();
        return jwt;
    }

    private void requireCurrentSubject(String subject) {
        String authenticatedSubject = requireMemberJwt().getSubject();
        if (subject == null || !subject.equals(authenticatedSubject)) {
            throw denied();
        }
    }

    private static BusinessException denied() {
        return new BusinessException("USER_CONTEXT_NOT_FOUND", HttpStatus.FORBIDDEN);
    }

    private Optional<WorkingContextView> currentWorking(CurrentActorContext actor, boolean lock, boolean workflow) {
        if (actor == null || actor.membershipId() == null || actor.subject() == null) {
            throw denied();
        }

        if (workflow || isApprovedWorkflowActor(actor)) {
            actor = resolveWorkflowMember(actor);
        } else {
            actor = refreshCurrentContext(actor);
        }

        var candidates = workingContexts.findByMemberIdAndWorkingStatusIn(actor.membershipId(),
                List.of("PENDING", "WORKING"));

        if (candidates.size() != 1) {
            return Optional.empty();
        }

        MemberWorkingContext work = candidates.getFirst();
        if (lock) {
            work = workingContexts.lockById(work.getWorkingId()).orElseThrow(MemberContextApiImpl::denied);
            entityManager.refresh(work, LockModeType.PESSIMISTIC_WRITE);
        }

        if (!"WORKING".equals(work.getWorkingStatus()) || !work.getWorkingId().equals(actor.workingId())
                || !actor.membershipId().equals(work.getMemberId())
                || !java.util.Objects.equals(actor.membershipScope(), work.getWorkingScope())) {
            return Optional.empty();
        }

        String expectedType = ("MERCHANT_OWNER".equals(actor.membershipType())
                || "GROUP_OWNER".equals(actor.membershipType())) ? "OWNER" : "STAFF";
        if (!expectedType.equals(work.getMemberType()) || work.getRoleId() == null || work.getRoleId().isBlank()) {
            return Optional.empty();
        }
        String expectedPlace = "GROUP".equals(work.getWorkingScope()) ? actor.groupId()
                : ("STORE".equals(work.getWorkingScope()) ? actor.storeId() : actor.merchantId());
        if ((!"GROUP".equals(work.getWorkingScope()) && !"STORE".equals(work.getWorkingScope())
                && !"MERCHANT".equals(work.getWorkingScope()))
                || !java.util.Objects.equals(expectedPlace, work.getWorkingSpaceId()))
            return Optional.empty();
        try {
            var start = WorkTermDates.start(work.getWorkingStart(), work.getTimeZoneId());
            var end = WorkTermDates.end(work.getWorkingStart(), work.getWorkingEnd(), work.getTimeZoneId());
            var now = java.time.Instant.now();
            if (now.isBefore(start) || (end != null && !now.isBefore(end)))
                return Optional.empty();
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        return Optional.of(new WorkingContextView(work.getWorkingId(), work.getMemberId(), work.getWorkingSpaceId(),
                work.getWorkingScope(), work.getMemberType(), work.getRoleId(), work.getWorkingStart(),
                work.getWorkingEnd(), work.getTimeZoneId(), work.getWorkingStatus(), work.getVersion()));
    }

    @Override
    public Optional<WorkingContextView> findCurrentWorking(CurrentActorContext actor) {
        return currentWorking(actor, false, false);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<WorkingContextView> lockCurrentWorking(CurrentActorContext actor) {
        return currentWorking(actor, true, false);
    }

    @Override
    public Optional<WorkingContextView> findWorkflowWorking(CurrentActorContext actor) {
        return currentWorking(actor, false, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<WorkingContextView> lockWorkflowWorking(CurrentActorContext actor) {
        return currentWorking(actor, true, true);
    }

    @Override
    public MemberWorkingSpaceDto findMemberWorkspace(String subject) {
        requireCurrentSubject(subject);
        CurrentActorContext actor = initMemberContext();
        boolean owner = actor.assignmentOwner();
        boolean merchantView = "MERCHANT".equals(actor.membershipScope())
                || "BUSINESS".equals(actor.membershipScope());
        return new MemberWorkingSpaceDto(actor.subject(), actor.membershipType(), actor.merchantId(),
                actor.membershipId(), actor.storeId(), actor.membershipScope(), owner, merchantView,
                "BUSINESS".equals(actor.membershipScope()), AccountStatus.ACTIVE);
    }

    @Override
    public CurrentActorContext initMemberContext() {
        return initMemberContext(null, null, null);
    }

    @Override
    public CurrentActorContext initMemberContext(MembershipDomain domain, String merchantId, String storeId) {
        var jwt = requireMemberJwt();
        Membership member = repository.findBySubject(jwt.getSubject()).orElseThrow(MemberContextApiImpl::denied);
        return resolveWorkingContext(member, domain, merchantId, storeId, jwt.getIssuer().toString());
    }

    @Override
    public CurrentActorContext resolveWorkflowMember(CurrentActorContext saved) {
        if (saved == null || saved.membershipId() == null || saved.subject() == null
                || saved.issuer() == null || !saved.issuer().equals(memberIssuer))
            throw denied();
        Membership member = repository.findById(saved.membershipId()).orElseThrow(MemberContextApiImpl::denied);
        if (!saved.subject().equals(member.subject()))
            throw denied();
        var current = resolveWorkingContext(member, saved.membershipDomain(), saved.merchantId(), saved.storeId(),
                saved.issuer());
        // V5_34 giữ ID phân công Merchant làm working ID, cho phép kiểm tra bằng chứng
        // workflow đã lưu.
        String expectedWork = saved.workingId() == null ? saved.workAssignmentId() : saved.workingId();
        if (!java.util.Objects.equals(expectedWork, current.workingId())
                || !java.util.Objects.equals(saved.bindingId(), current.bindingId()))
            throw denied();
        return current;
    }

    @Override
    public List<CurrentActorContext> findGroupWorkflowMembers(String groupId) {
        if (groupId == null)
            return List.of();
        var candidates = workingContexts.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus("GROUP", groupId,
                "WORKING");
        return workflowMembers(candidates, null, null).stream().filter(actor -> groupId.equals(actor.groupId()))
                .toList();
    }

    @Override
    public List<CurrentActorContext> findWorkflowMembers(String merchantId, String storeId) {
        var branch = branches.findActiveMerchantBranch(merchantId).orElseThrow(MemberContextApiImpl::denied);
        List<MemberWorkingContext> candidates = new ArrayList<>(
                workingContexts.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus("MERCHANT", merchantId, "WORKING"));
        if (branch.groupId() != null)
            candidates.addAll(
                    workingContexts.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus("GROUP", branch.groupId(),
                            "WORKING"));
        if (storeId != null)
            candidates.addAll(
                    workingContexts.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus("STORE", storeId, "WORKING"));
        return workflowMembers(candidates, merchantId, storeId);
    }

    private List<CurrentActorContext> workflowMembers(List<MemberWorkingContext> candidates, String merchantId,
            String storeId) {
        List<CurrentActorContext> result = new ArrayList<>();
        for (var candidate : candidates) {
            try {
                Membership member = repository.findById(candidate.getMemberId())
                        .orElseThrow(MemberContextApiImpl::denied);
                result.add(resolveWorkingContext(member, null, merchantId, storeId, memberIssuer));
            } catch (BusinessException ex) {
                // Chỉ trả actor còn hiệu lực trong nhánh được yêu cầu.
            }
        }
        return result.stream().distinct().toList();
    }

    @Override
    public Optional<String> findWorkflowContactEmail(CurrentActorContext actor) {
        CurrentActorContext current = resolveWorkflowMember(actor);
        return repository.findById(current.membershipId()).map(Membership::email)
                .filter(email -> !email.isBlank());
    }

    @Override
    public CurrentActorContext refreshCurrentContext(CurrentActorContext current) {
        if (current == null || current.subject() == null || current.membershipId() == null
                || current.issuer() == null) {
            throw denied();
        }

        requireCurrentSubject(current.subject());
        CurrentActorContext refreshed = initMemberContext(current.membershipDomain(), current.merchantId(),
                current.storeId());
        if (!current.membershipId().equals(refreshed.membershipId())
                || !current.issuer().equals(refreshed.issuer())) {
            throw denied();
        }
        return refreshed;
    }

    @Override
    public Optional<String> findOwnActiveRoleId(CurrentActorContext current) {
        if (isApprovedWorkflowActor(current))
            return findWorkflowActiveRoleId(current);
        CurrentActorContext refreshed = refreshCurrentContext(current);
        if (!refreshed.equals(current))
            throw denied();
        return Optional.of(refreshed.roleId());
    }

    @Override
    public Optional<String> findWorkflowActiveRoleId(CurrentActorContext saved) {
        return Optional.of(resolveWorkflowMember(saved).roleId());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> lockOwnActiveRoleId(CurrentActorContext current) {
        var locked = isApprovedWorkflowActor(current) ? lockWorkflowMember(current) : lockCurrentContext(current);
        return Optional.of(locked.roleId());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> lockWorkflowActiveRoleId(CurrentActorContext current) {
        return Optional.of(lockWorkflowMember(current).roleId());
    }

    private boolean isApprovedWorkflowActor(CurrentActorContext actor) {
        ApprovedExecutionActorApi provider = approvedActors.getIfAvailable();
        if (provider == null || actor == null)
            return false;
        var approved = provider.currentApprovedActor();
        return approved.isPresent() && actor.equals(resolveWorkflowMember(approved.get()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CurrentActorContext lockCurrentContext(CurrentActorContext current) {
        return lockContext(current, false);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public CurrentActorContext lockWorkflowMember(CurrentActorContext savedContext) {
        return lockContext(savedContext, true);
    }

    private CurrentActorContext lockContext(CurrentActorContext supplied, boolean workflow) {
        if (TransactionSynchronizationManager.isCurrentTransactionReadOnly())
            throw denied();
        CurrentActorContext current = workflow ? resolveWorkflowMember(supplied) : refreshCurrentContext(supplied);
        if (!workflow && !current.equals(supplied))
            throw denied();
        // Thứ tự khóa tổ chức toàn cục: Group, Merchant, Store. Actor
        // MERCHANT/STORE có groupId null nên tra Group cha từ nhánh Merchant.
        String branchGroupId = current.groupId();
        if (branchGroupId == null && current.merchantId() != null) {
            branchGroupId = branches.findActiveMerchantBranch(current.merchantId())
                    .map(branch -> branch.groupId()).orElse(null);
        }
        if (branchGroupId != null && !"ACTIVE".equals(groups.lockById(branchGroupId).status()))
            throw denied();
        if (current.merchantId() != null)
            merchants.lockActiveMerchant(current.merchantId());
        if (current.storeId() != null) {
            stores.lockActiveStore(current.storeId());
            bindings.lockActiveBinding(current.merchantId(), current.storeId());
        }
        Membership member = repository.lockMember(current.membershipId(), current.subject())
                .orElseThrow(MemberContextApiImpl::denied);
        entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
        var work = workingContexts.lockById(current.workingId()).orElseThrow(MemberContextApiImpl::denied);
        entityManager.refresh(work, LockModeType.PESSIMISTIC_WRITE);
        CurrentActorContext refreshed = workflow ? resolveWorkflowMember(current) : refreshCurrentContext(current);
        if (!current.equals(refreshed))
            throw denied();
        return refreshed;
    }

    private CurrentActorContext resolveWorkingContext(Membership member, MembershipDomain selector,
            String merchantId, String storeId, String issuer) {
        // Lazy expiry: đình chỉ đã qua mốc thì mở lại (REQUIRES_NEW, khóa
        // dòng + kiểm tra lại) rồi nạp lại entity trước khi xét trạng thái.
        if (AccountStatusGuard.suspensionDue(member, Instant.now())
                && suspensionExpiry.expireSuspensionIfNeeded(member.membershipId())) {
            entityManager.refresh(member);
        }
        AccountStatusGuard.requireNotLockedOrSuspended(member);
        if (!"ACTIVE".equals(member.status()))
            throw denied();
        var candidates = workingContexts.findByMemberIdAndWorkingStatusIn(member.membershipId(),
                List.of("PENDING", "WORKING"));
        if (candidates.size() != 1)
            throw denied();
        var work = candidates.getFirst();
        if (!"WORKING".equals(work.getWorkingStatus()) || work.getRoleId() == null || work.getRoleId().isBlank())
            throw denied();
        try {
            var now = java.time.Instant.now();
            var start = WorkTermDates.start(work.getWorkingStart(), work.getTimeZoneId());
            var end = WorkTermDates.end(work.getWorkingStart(), work.getWorkingEnd(), work.getTimeZoneId());
            if (now.isBefore(start) || (end != null && !now.isBefore(end)))
                throw denied();
        } catch (IllegalArgumentException ex) {
            throw denied();
        }

        String scope = work.getWorkingScope();
        String place = work.getWorkingSpaceId();
        boolean owner = "OWNER".equals(work.getMemberType());
        if (!owner && !"STAFF".equals(work.getMemberType()))
            throw denied();
        MembershipDomain domain;
        String groupId;
        if ("GROUP".equals(scope)) {
            domain = MembershipDomain.GROUP;
            groupId = place;
            if (groups.findById(place).filter(group -> "ACTIVE".equals(group.status())).isEmpty())
                throw denied();
            if (merchantId != null && branches.findActiveMerchantBranch(merchantId)
                    .filter(branch -> place.equals(branch.groupId())).isEmpty())
                throw denied();
        } else if ("MERCHANT".equals(scope)) {
            domain = MembershipDomain.MERCHANT;
            if (merchantId != null && !place.equals(merchantId))
                throw denied();
            merchantId = place;
            branches.findActiveMerchantBranch(place).orElseThrow(MemberContextApiImpl::denied);
            groupId = null;
        } else if ("STORE".equals(scope)) {
            if (owner || (storeId != null && !place.equals(storeId)))
                throw denied();
            if ("STORE".equals(work.getInvitationDomain()))
                domain = MembershipDomain.STORE;
            else if ("MERCHANT".equals(work.getInvitationDomain()))
                domain = MembershipDomain.MERCHANT;
            else
                throw denied();
            var branch = branches.findActiveStoreBranch(place).orElseThrow(MemberContextApiImpl::denied);
            if (merchantId != null && !merchantId.equals(branch.merchantId()))
                throw denied();
            merchantId = branch.merchantId();
            storeId = place;
            groupId = null;
        } else
            throw denied();
        // Fail-closed: chỉ cho phép selector khớp đúng MembershipDomain; ngoại lệ duy
        // nhất là GROUP thao tác trong nhánh Merchant đã chỉ định.
        if (selector != null && selector != domain) {
            boolean groupOperatingInMerchant = domain == MembershipDomain.GROUP
                    && selector == MembershipDomain.MERCHANT
                    && merchantId != null;
            if (!groupOperatingInMerchant) {
                throw denied();
            }
        }

        MerchantStoreAssignmentApi.Binding binding = null;
        if (storeId != null) {
            String selectedMerchant = merchantId;
            if (selectedMerchant == null || stores.findStatus(storeId) != StoreStatus.ACTIVE)
                throw denied();
            binding = bindings.findActiveAssignmentByStoreId(storeId)
                    .filter(item -> selectedMerchant.equals(item.merchantId()))
                    .orElseThrow(MemberContextApiImpl::denied);
        }
        String type = domain.name() + (owner ? "_OWNER" : "_STAFF");
        return new CurrentActorContext(scope, member.subject(), member.membershipId(), merchantId, type, domain,
                storeId, null, null, member.version(), null, null, issuer, member.status(),
                binding == null ? null : binding.assignmentId(), binding == null ? null : binding.version(),
                groupId, work.getWorkingId(), work.getRoleId());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public String lockAuthenticatedGroupOwnerForStatus(String groupId) {
        var jwt = requireMemberJwt();
        var member = repository.findBySubject(jwt.getSubject()).orElseThrow(MemberContextApiImpl::denied);
        var locked = repository.lockMember(member.membershipId(), jwt.getSubject())
                .orElseThrow(MemberContextApiImpl::denied);
        entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(locked.status()))
            throw denied();
        var current = workingContexts.findByMemberIdAndWorkingStatusIn(locked.membershipId(), List.of("WORKING"));
        if (current.size() != 1)
            throw denied();
        var work = workingContexts.lockById(current.getFirst().getWorkingId())
                .orElseThrow(MemberContextApiImpl::denied);
        entityManager.refresh(work, LockModeType.PESSIMISTIC_WRITE);
        if (!"WORKING".equals(work.getWorkingStatus()) || !"OWNER".equals(work.getMemberType())
                || !"GROUP".equals(work.getWorkingScope()) || !groupId.equals(work.getWorkingSpaceId()))
            throw denied();
        var now = Instant.now();
        var end = WorkTermDates.end(work.getWorkingStart(), work.getWorkingEnd(), work.getTimeZoneId());
        if (now.isBefore(WorkTermDates.start(work.getWorkingStart(), work.getTimeZoneId()))
                || (end != null && !now.isBefore(end)))
            throw denied();
        return locked.membershipId();
    }
}
