package com.posadvance.platform.membership.internal.service.working;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.working.JoinWorkingRequest;
import com.posadvance.platform.membership.api.identity.NativeStoreIdentityApi;
import com.posadvance.platform.membership.internal.service.invitation.InvitationApprovalVerifier;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingHistoryRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberWorkingWriteApiImpl implements MemberWorkingWriteApi {
    private final MemberWorkingContextRepository workings;
    private final MemberWorkingHistoryRepository histories;
    private final MemberContextRepository members;
    private final CurrentActorContextProvider actors;
    private final NativeIdentityFenceApi identityFence;
    private final AuthorizationApi authorization;
    private final BusinessRoleQueryApi roles;
    private final MerchantQueryApi merchants;
    private final MerchantStoreAssignmentApi bindings;
    private final StoreQueryApi stores;
    private final OrganizationBranchApi branches;
    private final GroupQueryApi groups;
    private final EntityManager entityManager;
    private final ObjectMapper mapper;
    private final InvitationApprovalVerifier invitations;
    private final NativeStoreIdentityApi nativeIdentity;

    private BusinessException denied() {
        return new BusinessException("WORKING_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private String required(String value, String code) {
        if (value == null || value.isBlank()) throw new BusinessException(code, HttpStatus.BAD_REQUEST);
        return value.trim();
    }

    private ZoneId validateDates(LocalDate start, LocalDate end, String zone) {
        if (start == null || (end != null && !end.isAfter(start))) {
            throw new BusinessException("WORKING_DATES_INVALID", HttpStatus.BAD_REQUEST);
        }
        try {
            return ZoneId.of(required(zone, "WORKING_TIME_ZONE_REQUIRED"));
        } catch (DateTimeException ex) {
            throw new BusinessException("WORKING_TIME_ZONE_INVALID", HttpStatus.BAD_REQUEST);
        }
    }

    private WorkingContextView view(MemberWorkingContext work) {
        return new WorkingContextView(work.getWorkingId(), work.getMemberId(), work.getWorkingSpaceId(),
                work.getWorkingScope(), work.getMemberType(), work.getRoleId(), work.getWorkingStart(),
                work.getWorkingEnd(), work.getTimeZoneId(), work.getWorkingStatus(), work.getVersion());
    }

    String snapshot(MemberWorkingContext work, Membership member) {
        try {
            var snapshot = new java.util.LinkedHashMap<String, Object>();
            snapshot.put("working", view(work));
            snapshot.put("memberStatus", member.status());
            snapshot.put("memberStatusReason", member.statusReason());
            return mapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("WORKING_HISTORY_SERIALIZATION_FAILED", ex);
        }
    }

    void writeHistory(MemberWorkingContext work, Membership member, CurrentActorContext actor, String action,
            String before, String reason) {
        var branch = targetBranch(actor, work.getWorkingScope(), work.getWorkingSpaceId());
        writeHistory(work, member, branch, actor.membershipId(), action, before, reason);
    }

    void writeHistory(MemberWorkingContext work, Membership member, OrganizationBranchApi.Branch branch,
            String actorId, String action, String before, String reason) {
        histories.save(MemberWorkingHistory.builder().workingId(work.getWorkingId()).memberId(work.getMemberId())
                .workingScope(work.getWorkingScope()).workingSpaceId(work.getWorkingSpaceId())
                .groupId(branch.groupId()).merchantId(branch.merchantId()).storeId(branch.storeId()).action(action)
                .beforeSnapshot(before).afterSnapshot(snapshot(work, member)).changedBy(actorId)
                .reason(reason).build());
    }

    private void requireNoLegacyWork(String memberId) {
        if (members.hasUnreconciledLegacyWork(memberId)) {
            throw new BusinessException("LEGACY_WORK_RECONCILIATION_REQUIRED", HttpStatus.CONFLICT);
        }
    }

    OrganizationBranchApi.Branch targetBranch(CurrentActorContext actor, String scope, String spaceId) {
        if (actor == null || actor.membershipId() == null
                || actor.subject() == null) throw denied();
        OrganizationBranchApi.Branch branch;
        if ("GROUP".equals(scope)) {
            if (!"GROUP".equals(actor.membershipScope()) || !Objects.equals(actor.groupId(), spaceId)
                    || groups.findById(spaceId).filter(group -> "ACTIVE".equals(group.status())).isEmpty()) throw denied();
            return new OrganizationBranchApi.Branch(spaceId, null, null);
        } else if ("MERCHANT".equals(scope)) {
            branch = branches.findActiveMerchantBranch(spaceId).orElseThrow(this::denied);
        } else if ("STORE".equals(scope)) {
            branch = branches.findActiveStoreBranch(spaceId).orElseThrow(this::denied);
        } else {
            throw denied();
        }
        if ("GROUP".equals(actor.membershipScope())) {
            if (actor.groupId() == null || !actor.groupId().equals(branch.groupId())) throw denied();
        } else if ("MERCHANT".equals(actor.membershipScope())) {
            if (!Objects.equals(actor.merchantId(), branch.merchantId())) throw denied();
        } else if ("STORE".equals(actor.membershipScope())) {
            if (!"STORE".equals(scope) || !Objects.equals(actor.storeId(), spaceId)
                    || !Objects.equals(actor.merchantId(), branch.merchantId())) throw denied();
        } else throw denied();
        return branch;
    }

    private void requireOrganizationTimeZone(CurrentActorContext actor, String scope, String spaceId, ZoneId zone) {
        var branch = targetBranch(actor, scope, spaceId);
        String configured;
        if ("STORE".equals(scope)) configured = stores.findStoreTimeZone(spaceId).orElseThrow(this::denied);
        else if ("GROUP".equals(scope)) configured = groups.findById(spaceId).orElseThrow(this::denied).timeZoneId();
        else configured = merchants.findMerchantTimeZone(branch.merchantId()).orElseThrow(this::denied);
        if (!configured.equals(zone.getId())) {
            throw new BusinessException("WORKING_TIME_ZONE_MISMATCH", HttpStatus.CONFLICT);
        }
    }

    private void lockMutationBranches(CurrentActorContext actor, List<OrganizationBranchApi.Branch> targets) {
        var merchantIds = new java.util.TreeSet<String>();
        var groupIds = new java.util.TreeSet<String>();
        var storeOwners = new java.util.TreeMap<String, String>();
        var selected = actor.merchantId() == null ? null
                : branches.findActiveMerchantBranch(actor.merchantId()).orElseThrow(this::denied);
        if (actor.merchantId() != null) merchantIds.add(actor.merchantId());
        if (actor.groupId() != null) groupIds.add(actor.groupId());
        if (selected != null && selected.groupId() != null) groupIds.add(selected.groupId());
        if (actor.storeId() != null) storeOwners.put(actor.storeId(), actor.merchantId());
        for (var target : targets) {
            if (target.merchantId() != null) merchantIds.add(target.merchantId());
            if (target.groupId() != null) groupIds.add(target.groupId());
            if (target.storeId() != null) storeOwners.put(target.storeId(), target.merchantId());
        }
        for (String merchant : merchantIds) merchants.lockActiveMerchant(merchant);
        for (String group : groupIds) if (!"ACTIVE".equals(groups.lockById(group).status())) throw denied();
        for (String store : storeOwners.keySet()) stores.lockActiveStore(store);
        storeOwners.forEach((store, merchant) -> bindings.lockActiveBinding(merchant, store));
    }

    private void authorizeMutation(CurrentActorContext actor, String action) {
        authorizeMutationAny(actor, List.of(action));
    }

    private void authorizeMutationAny(CurrentActorContext actor, List<String> actions) {
        for (String action : actions) {
            var decision = authorization.lockAndAuthorize(action, actor.storeId(), actor.subject());
            if (decision != null && decision.isAllowed()
                    && Objects.equals(actor.membershipId(), decision.membershipId())
                    && Objects.equals(actor.merchantId(), decision.merchantId())) return;
        }
        throw denied();
    }

    private Membership lockMember(String memberId, String subject) {
        Membership member = members.lockMember(memberId, subject).orElseThrow(this::denied);
        entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
        return member;
    }

    <T> T withTarget(String memberId, String scope, String spaceId, String action,
            java.util.function.BiFunction<CurrentActorContext, Membership, T> operation) {
        return withTarget(memberId, scope, spaceId, List.of(action), operation);
    }

    <T> T withTarget(String memberId, String scope, String spaceId, List<String> actions,
            java.util.function.BiFunction<CurrentActorContext, Membership, T> operation) {
        CurrentActorContext actor = actors.current();
        if (actor == null || actor.subject() == null || actor.subject().isBlank()
                || Objects.equals(actor.membershipId(), memberId)) throw denied();
        Membership observed = members.findById(memberId).orElseThrow(this::denied);
        if (observed.subject() == null || observed.subject().isBlank()) throw denied();
        return identityFence.withinUsers(List.of(actor.subject(), observed.subject()), () -> {
            var branch = targetBranch(actor, scope, spaceId);
            lockMutationBranches(actor, List.of(branch));
            if (!branch.equals(targetBranch(actor, scope, spaceId))) throw denied();
            boolean actorFirst = actor.membershipId().compareTo(memberId) < 0;
            if (actorFirst) lockMember(actor.membershipId(), actor.subject());
            Membership member = lockMember(memberId, observed.subject());
            if (!actorFirst) lockMember(actor.membershipId(), actor.subject());
            authorizeMutationAny(actor, actions);
            return operation.apply(actor, member);
        });
    }

    OrganizationBranchApi.Branch findBranch(MemberWorkingContext work, boolean strict) {
        String place = work.getWorkingSpaceId();
        return switch (work.getWorkingScope()) {
            case "GROUP" -> {
                if (strict && groups.findById(place).filter(group -> "ACTIVE".equals(group.status())).isEmpty()) {
                    throw denied();
                }
                yield new OrganizationBranchApi.Branch(place, null, null);
            }
            case "MERCHANT" -> branches.findActiveMerchantBranch(place).orElseGet(() -> {
                if (strict) throw denied();
                return new OrganizationBranchApi.Branch(null, place, null);
            });
            case "STORE" -> branches.findActiveStoreBranch(place).orElseGet(() -> {
                if (strict) throw denied();
                return new OrganizationBranchApi.Branch(null, null, place);
            });
            default -> throw denied();
        };
    }

    void lockBranch(OrganizationBranchApi.Branch branch) {
        if (branch.merchantId() != null) merchants.lockActiveMerchant(branch.merchantId());
        if (branch.groupId() != null && !"ACTIVE".equals(groups.lockById(branch.groupId()).status())) throw denied();
        if (branch.storeId() != null) {
            stores.lockActiveStore(branch.storeId());
            bindings.lockActiveBinding(branch.merchantId(), branch.storeId());
        }
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void applyScheduledTransition(String workingId, java.time.Instant asOf) {
        var observed = workings.findByWorkingId(workingId).orElse(null);
        if (observed == null || "INACTIVE".equals(observed.getWorkingStatus())) return;
        var target = members.findById(observed.getMemberId()).orElseThrow(this::denied);
        identityFence.withinUsers(List.of(target.subject()), () -> {
            LocalDate observedDay = asOf.atZone(validateDates(observed.getWorkingStart(),
                    observed.getWorkingEnd(), observed.getTimeZoneId())).toLocalDate();
            OrganizationBranchApi.Branch lockedBranch = null;
            if ("PENDING".equals(observed.getWorkingStatus()) && !observedDay.isBefore(observed.getWorkingStart())
                    && (observed.getWorkingEnd() == null || observedDay.isBefore(observed.getWorkingEnd()))) {
                lockedBranch = findBranch(observed, true);
                lockBranch(lockedBranch);
                if (!lockedBranch.equals(findBranch(observed, true))) throw denied();
            }
            String memberId = target.membershipId();
            Membership member = members.lockMember(memberId, target.subject()).orElseThrow(this::denied);
            entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
            var work = lockWorking(workingId, memberId);
            LocalDate today = asOf.atZone(validateDates(work.getWorkingStart(), work.getWorkingEnd(),
                    work.getTimeZoneId())).toLocalDate();
            if ("INACTIVE".equals(work.getWorkingStatus())) return null;

            String actorId = "SYSTEM_WORKING_SCHEDULER";
            boolean expires = work.getWorkingEnd() != null && !today.isBefore(work.getWorkingEnd());
            String before = snapshot(work, member);
            OrganizationBranchApi.Branch branch;
            if (expires) {
                branch = findBranch(work, false);
                work.changeStatus("INACTIVE", actorId);
                markMemberWithoutWork(member);
            } else {
                if (!"PENDING".equals(work.getWorkingStatus()) || !"ACTIVE".equals(member.status())
                        || today.isBefore(work.getWorkingStart())) return null;
                if (lockedBranch == null || !lockedBranch.equals(findBranch(work, true))) return null;
                branch = lockedBranch;
                roles.lockRoleForScheduledActivation(work.getRoleId(), work.getWorkingScope(),
                        branch.merchantId(), branch.groupId());
                work.changeStatus("WORKING", actorId);
            }
            entityManager.flush();
            writeHistory(work, member, branch, actorId, expires ? "EXPIRE" : "ACTIVATE", before, null);
            reconcileNativeStore(work, member);
            return null;
        });
    }

    void reconcileNativeStore(MemberWorkingContext work, Membership member) {
        if ("STORE".equals(work.getWorkingScope()) && "STORE".equals(work.getInvitationDomain())) {
            nativeIdentity.recompute(member.subject());
        }
    }

    MemberWorkingContext lockWorking(String id, String memberId) {
        MemberWorkingContext work = workings.lockById(id).orElseThrow(this::denied);
        entityManager.refresh(work, LockModeType.PESSIMISTIC_WRITE);
        if (!memberId.equals(work.getMemberId())) throw denied();
        return work;
    }

    private WorkingContextView saveChange(MemberWorkingContext work, Membership member, CurrentActorContext actor,
            String action, String before, String reason) {
        MemberWorkingContext saved = workings.save(work);
        entityManager.flush();
        writeHistory(saved, member, actor, action, before, reason);
        return view(saved);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public WorkingContextView joinWorking(JoinWorkingRequest request) {
        if (request == null) throw new BusinessException("WORKING_REQUEST_REQUIRED", HttpStatus.BAD_REQUEST);
        var terms = invitations.requireAcceptance(request);
        CurrentActorContext issuer = terms.issuer();
        if (terms.subject().equals(issuer.subject())) throw denied();
        Membership observed = members.findBySubject(terms.subject()).orElseThrow(this::denied);
        Membership member = members.lockMember(observed.membershipId(), terms.subject()).orElseThrow(this::denied);
        entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(member.status())) throw denied();
        String memberId = member.membershipId();
        requireNoLegacyWork(memberId);
        if (!workings.findByMemberIdAndWorkingStatusIn(memberId, List.of("PENDING", "WORKING")).isEmpty()) {
            throw new BusinessException("WORKING_CONFLICT", HttpStatus.CONFLICT);
        }
        ZoneId zone = validateDates(terms.start(), terms.end(), terms.zone());
        requireOrganizationTimeZone(issuer, terms.scope(), terms.spaceId(), zone);
        LocalDate today = LocalDate.now(zone);
        if (terms.end() != null && !today.isBefore(terms.end())) {
            throw new BusinessException("WORKING_EXPIRED", HttpStatus.CONFLICT);
        }
        String status = today.isBefore(terms.start()) ? "PENDING" : "WORKING";
        var work = MemberWorkingContext.builder().memberId(memberId).workingSpaceId(terms.spaceId())
                .workingScope(terms.scope()).invitationDomain(request.invitationDomain().name()).memberType("STAFF").roleId(terms.roleId()).workingStart(terms.start())
                .workingEnd(terms.end()).timeZoneId(zone.getId()).workingStatus(status)
                .createdBy(issuer.membershipId()).build();
        return saveChange(work, member, issuer, "JOIN", null, request.invitationId());
    }

    private WorkingContextView modify(String workingId, String action, String reason,
            java.util.function.BiConsumer<MemberWorkingContext, Membership> change) {
        return modify(workingId, action, List.of(action), reason, change);
    }

    private WorkingContextView modify(String workingId, String action, List<String> authorizeActions,
            String reason, java.util.function.BiConsumer<MemberWorkingContext, Membership> change) {
        MemberWorkingContext observed = workings.findByWorkingId(required(workingId, "WORKING_REQUIRED"))
                .orElseThrow(this::denied);
        return withTarget(observed.getMemberId(), observed.getWorkingScope(), observed.getWorkingSpaceId(),
                authorizeActions,
                (actor, member) -> {
                    MemberWorkingContext work = lockWorking(workingId, member.membershipId());
                    if (!"STAFF".equals(work.getMemberType())) throw denied();
                    String before = snapshot(work, member);
                    change.accept(work, member);
                    if (before.equals(snapshot(work, member))) return view(work);
                    work.changeStatus(work.getWorkingStatus(), actor.membershipId());
                    var updated = saveChange(work, member, actor, action, before, reason);
                    reconcileNativeStore(work, member);
                    return updated;
                });
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void replaceRetiredRoles(List<String> workingIds, String retiredRole, String replacementRole) {
        // Lịch sử vẫn là ROLE_ASSIGNMENT nhưng quyền thao tác là quản lý
        // role (mã mới hoặc mã cũ chuyển đổi), khớp PATCH ngừng dùng.
        mutateBatch(workingIds, workingId -> modify(workingId, "ROLE_ASSIGNMENT",
                List.of("MEMBER_ROLE_MANAGE", "ROLE_MANAGEMENT"), "ROLE_RETIREMENT", (work, member) -> {
            if (!retiredRole.equals(work.getRoleId()) || "INACTIVE".equals(work.getWorkingStatus())) {
                throw new BusinessException("ROLE_MEMBER_STATE_CONFLICT", HttpStatus.CONFLICT);
            }
            // Thay thế khi ngừng dùng: trần classification + capability
            // theo actor quản lý role, không đòi ROLE_ASSIGNMENT riêng.
            roles.lockReplacementRole(replacementRole, member.membershipId(), work.getWorkingScope(), work.getWorkingSpaceId());
            // Membership lock drains authorized writes for the old role. Keep any account restriction.
            work.changeRole(replacementRole, actors.current().membershipId());
        }), Integer.MAX_VALUE);
    }

    @Override
    @Transactional
    public WorkingContextView updateRole(String workingId, String roleId, String reason) {
        String requested = required(roleId, "ROLE_REQUIRED");
        return modify(workingId, "ROLE_ASSIGNMENT", reason, (work, member) -> {
            if (!"INACTIVE".equals(member.status()) || "INACTIVE".equals(work.getWorkingStatus())) {
                throw new BusinessException("MEMBER_MUST_BE_INACTIVE", HttpStatus.CONFLICT);
            }
            if (requested.equals(work.getRoleId())) return;
            roles.lockAssignableRole(requested, member.membershipId(), work.getWorkingScope(), work.getWorkingSpaceId());
            work.changeRole(requested, actors.current().membershipId());
        });
    }

    @Override
    @Transactional
    public List<WorkingContextView> bulkUpdateRole(List<String> workingIds, String roleId, String reason) {
        return mutateBatch(workingIds, id -> updateRole(id, roleId, reason), 100);
    }

    @Override
    @Transactional
    public List<WorkingContextView> bulkSetMemberSuspended(List<String> workingIds, boolean suspended, String reason) {
        required(reason, "MEMBER_STATUS_REASON_REQUIRED");
        return mutateBatch(workingIds, id -> suspended ? suspendMember(id, reason) : activateMember(id, reason), 100);
    }

    private List<WorkingContextView> mutateBatch(List<String> workingIds,
            java.util.function.Function<String, WorkingContextView> action, int maximum) {
        if (workingIds == null || workingIds.isEmpty() || workingIds.size() > maximum) {
            throw new BusinessException("WORKING_BATCH_INVALID", HttpStatus.BAD_REQUEST);
        }
        var ids = new java.util.TreeSet<String>();
        var subjects = new java.util.TreeSet<String>();
        var participants = new java.util.TreeMap<String, String>();
        var actor = actors.current();
        if (actor == null || actor.subject() == null || actor.subject().isBlank()) throw denied();
        subjects.add(actor.subject());
        participants.put(actor.membershipId(), actor.subject());
        for (String id : workingIds) {
            if (!ids.add(required(id, "WORKING_REQUIRED"))) {
                throw new BusinessException("WORKING_BATCH_DUPLICATE", HttpStatus.BAD_REQUEST);
            }
            var work = workings.findByWorkingId(id).orElseThrow(this::denied);
            var member = members.findById(work.getMemberId()).orElseThrow(this::denied);
            if (member.subject() == null || member.subject().isBlank()) throw denied();
            if (actor.membershipId().equals(member.membershipId())) throw denied();
            subjects.add(member.subject());
            participants.put(member.membershipId(), member.subject());
        }
        return identityFence.withinUsers(List.copyOf(subjects), () -> {
            var targets = ids.stream().map(id -> workings.findByWorkingId(id).orElseThrow(this::denied))
                    .map(work -> targetBranch(actor, work.getWorkingScope(), work.getWorkingSpaceId())).toList();
            lockMutationBranches(actor, targets);
            participants.forEach(this::lockMember);
            var result = new java.util.ArrayList<WorkingContextView>();
            for (String id : ids) result.add(action.apply(id));
            return List.copyOf(result);
        });
    }

    @Override
    @Transactional
    public WorkingContextView activateWorking(String workingId, String reason) {
        return modify(workingId, "MEMBERSHIP_MANAGEMENT", reason, (work, member) -> {
            if (!"PENDING".equals(work.getWorkingStatus())) throw new BusinessException("WORKING_STATE_INVALID", HttpStatus.CONFLICT);
            LocalDate today = LocalDate.now(validateDates(work.getWorkingStart(), work.getWorkingEnd(), work.getTimeZoneId()));
            if (today.isBefore(work.getWorkingStart()) || (work.getWorkingEnd() != null && !today.isBefore(work.getWorkingEnd()))) {
                throw new BusinessException("WORKING_OUTSIDE_VALIDITY", HttpStatus.CONFLICT);
            }
            roles.lockAssignableRole(work.getRoleId(), member.membershipId(), work.getWorkingScope(), work.getWorkingSpaceId());
            work.changeStatus("WORKING", actors.current().membershipId());
        });
    }

    @Override
    @Transactional
    public WorkingContextView terminateWorking(String workingId, String reason) {
        return modify(workingId, "MEMBERSHIP_TERMINATION", reason, (work, member) -> {
            if ("INACTIVE".equals(work.getWorkingStatus())) throw new BusinessException("WORKING_STATE_INVALID", HttpStatus.CONFLICT);
            work.changeStatus("INACTIVE", actors.current().membershipId());
            markMemberWithoutWork(member);
        });
    }

    private void markMemberWithoutWork(Membership member) {
        // Chỉ ACTIVE mới xuống INACTIVE vòng đời; khóa admin/đình chỉ giữ
        // nguyên trạng thái và origin, không bị chấm dứt công việc ghi đè.
        if ("ACTIVE".equals(member.status())) {
            member.status("INACTIVE");
            member.statusReason("WORK_ENDED");
            member.statusOrigin("LIFECYCLE");
        }
    }

    @Override
    @Transactional
    public WorkingContextView expireWorking(String workingId, String reason) {
        return modify(workingId, "MEMBERSHIP_TERMINATION", reason, (work, member) -> {
            LocalDate today = LocalDate.now(validateDates(work.getWorkingStart(), work.getWorkingEnd(), work.getTimeZoneId()));
            if (work.getWorkingEnd() == null || today.isBefore(work.getWorkingEnd()) || "INACTIVE".equals(work.getWorkingStatus())) {
                throw new BusinessException("WORKING_NOT_EXPIRED", HttpStatus.CONFLICT);
            }
            work.changeStatus("INACTIVE", actors.current().membershipId());
            markMemberWithoutWork(member);
        });
    }

    @Override
    @Transactional
    public WorkingContextView suspendMember(String workingId, String reason) {
        required(reason, "MEMBER_SUSPENSION_REASON_REQUIRED");
        return modify(workingId, "MEMBERSHIP_MANAGEMENT", reason, (work, member) -> {
            if (!"ACTIVE".equals(member.status()) || "INACTIVE".equals(work.getWorkingStatus())) {
                throw new BusinessException("MEMBER_STATE_INVALID", HttpStatus.CONFLICT);
            }
            member.status("INACTIVE");
            member.statusReason("MANAGER_SUSPENSION");
            member.statusOrigin("LIFECYCLE");
        });
    }

    @Override
    @Transactional
    public WorkingContextView activateMember(String workingId, String reason) {
        return modify(workingId, "MEMBERSHIP_MANAGEMENT", reason, (work, member) -> {
            if (!"INACTIVE".equals(member.status()) || !"MANAGER_SUSPENSION".equals(member.statusReason())
                    || "ADMIN_LOCK".equals(member.statusOrigin())
                    || !"WORKING".equals(work.getWorkingStatus())) {
                throw new BusinessException("MEMBER_ACTIVATION_NOT_ALLOWED", HttpStatus.CONFLICT);
            }
            LocalDate today = LocalDate.now(validateDates(work.getWorkingStart(), work.getWorkingEnd(), work.getTimeZoneId()));
            if (today.isBefore(work.getWorkingStart()) || (work.getWorkingEnd() != null && !today.isBefore(work.getWorkingEnd()))) {
                throw new BusinessException("WORKING_OUTSIDE_VALIDITY", HttpStatus.CONFLICT);
            }
            roles.lockAssignableRole(work.getRoleId(), member.membershipId(), work.getWorkingScope(), work.getWorkingSpaceId());
            member.status("ACTIVE");
            member.statusReason(null);
            member.statusOrigin(null);
        });
    }

    @Override
    @Transactional
    public WorkingContextView updateTimeWorking(String workingId, LocalDate start, LocalDate end, String zone, String reason) {
        ZoneId validZone = validateDates(start, end, zone);
        return modify(workingId, "MEMBERSHIP_MANAGEMENT", reason, (work, member) -> {
            requireOrganizationTimeZone(actors.current(), work.getWorkingScope(), work.getWorkingSpaceId(), validZone);
            if (!"PENDING".equals(work.getWorkingStatus())) throw new BusinessException("WORKING_STATE_INVALID", HttpStatus.CONFLICT);
            if (!LocalDate.now(validZone).isBefore(start)) throw new BusinessException("WORKING_DATES_INVALID", HttpStatus.CONFLICT);
            work.changeDates(start, end, validZone.getId(), actors.current().membershipId());
        });
    }
}
