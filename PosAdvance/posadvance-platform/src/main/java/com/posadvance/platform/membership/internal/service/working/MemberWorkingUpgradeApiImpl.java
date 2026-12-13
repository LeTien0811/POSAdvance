package com.posadvance.platform.membership.internal.service.working;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.working.MemberWorkingUpgradeApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.role.MemberRoleRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingHistoryRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberWorkingUpgradeApiImpl implements MemberWorkingUpgradeApi {
    private final CurrentActorContextProvider actors;
    private final MemberContextApi contexts;
    private final MemberContextRepository members;
    private final MemberRoleRepository legacyRoles;
    private final MemberWorkingContextRepository workings;
    private final MemberWorkingHistoryRepository histories;
    private final MerchantQueryApi merchants;
    private final GroupQueryApi groups;
    private final GroupWriteApi groupWriter;
    private final BusinessRoleQueryApi roles;
    private final AuthorizationApi authorization;
    private final EntityManager entityManager;
    private final ObjectMapper mapper;

    private BusinessException denied() {
        return new BusinessException("GROUP_UPGRADE_DENIED", HttpStatus.FORBIDDEN);
    }

    private WorkingContextView view(MemberWorkingContext work) {
        return new WorkingContextView(work.getWorkingId(), work.getMemberId(), work.getWorkingSpaceId(),
                work.getWorkingScope(), work.getMemberType(), work.getRoleId(), work.getWorkingStart(),
                work.getWorkingEnd(), work.getTimeZoneId(), work.getWorkingStatus(), work.getVersion());
    }

    private String json(WorkingContextView view) {
        try {
            return mapper.writeValueAsString(view);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("WORKING_HISTORY_SERIALIZATION_FAILED", ex);
        }
    }

    private void record(MemberWorkingContext work, String groupId, String merchantId, String actorId,
            String action, String before) {
        histories.save(MemberWorkingHistory.builder().workingId(work.getWorkingId()).memberId(work.getMemberId())
                .workingScope(work.getWorkingScope()).workingSpaceId(work.getWorkingSpaceId()).groupId(groupId)
                .merchantId(merchantId).action(action).beforeSnapshot(before).afterSnapshot(json(view(work)))
                .changedBy(actorId).build());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkingContextView upgradeMerchantOwner(String merchantId, String groupId) {
        var actor = actors.current();
        if (actor == null || !actor.assignmentOwner() || !Objects.equals(actor.merchantId(), merchantId)) throw denied();
        merchants.lockActiveMerchant(merchantId);
        groupWriter.requireCreatedForOwnerUpgrade(groupId, merchantId, actor.subject());
        var group = groups.lockById(groupId);
        if (!"ACTIVE".equals(group.status()) || !merchants.findGroupId(merchantId).filter(groupId::equals).isPresent()) throw denied();
        var decision = authorization.lockAndAuthorize("MERCHANT_MANAGEMENT", actor.storeId(), actor.subject());
        if (decision == null || !decision.isAllowed() || !actor.membershipId().equals(decision.membershipId())
                || !merchantId.equals(decision.merchantId())) throw denied();
        var current = contexts.lockCurrentWorking(actor).orElseThrow(this::denied);
        if (!"OWNER".equals(current.memberType()) || !"MERCHANT".equals(current.scope())) throw denied();
        MemberWorkingContext oldWork = workings.lockById(current.workingId()).orElseThrow(this::denied);
        entityManager.refresh(oldWork, LockModeType.PESSIMISTIC_WRITE);
        String merchantOwnerRole = roles.lockSystemMerchantOwnerRole();
        if (!merchantOwnerRole.equals(oldWork.getRoleId())) throw denied();
        String groupOwnerRole = roles.lockSystemGroupOwnerRole();
        if (oldWork.getWorkingEnd() != null && !oldWork.getTimeZoneId().equals(group.timeZoneId())) {
            throw new BusinessException("GROUP_UPGRADE_TERM_TIME_ZONE_REVIEW_REQUIRED", HttpStatus.CONFLICT);
        }
        LocalDate start = LocalDate.now(ZoneId.of(group.timeZoneId()));
        if (oldWork.getWorkingEnd() != null && !start.isBefore(oldWork.getWorkingEnd())) {
            throw new BusinessException("WORKING_EXPIRED", HttpStatus.CONFLICT);
        }
        String before = json(view(oldWork));
        oldWork.changeStatus("INACTIVE", actor.membershipId());
        // Đóng projection cũ của Owner nếu còn tồn tại.
        for (var assignment : members.findMerchantAssignments(actor.membershipId())) {
            if (!merchantId.equals(assignment.getMerchantId()) || !"MERCHANT_OWNER".equals(assignment.getMembershipType())
                    || !"WORKING".equals(assignment.getWorkingStatus())) continue;
            var locked = members.lockMerchantAssignment(assignment.getMemberMerchantAssignmentId(),
                    actor.membershipId(), merchantId).orElseThrow(this::denied);
            entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
            locked.setWorkingStatus("INACTIVE");
            locked.setEndedAt(Instant.now());
            for (var link : legacyRoles.lockForWorkAssignment(actor.membershipId(),
                    locked.getMemberMerchantAssignmentId(), "MERCHANT")) {
                if (!"ACTIVE".equals(link.getStatus()) || link.getRevokedAt() != null) continue;
                link.setStatus("INACTIVE");
                link.setRevokedAt(LocalDateTime.now());
                link.setRevokedBy(actor.membershipId());
            }
        }
        entityManager.flush();
        record(oldWork, null, merchantId, actor.membershipId(), "UPGRADE_FROM_MERCHANT", before);
        MemberWorkingContext next = workings.save(MemberWorkingContext.builder().memberId(actor.membershipId())
                .workingScope("GROUP").workingSpaceId(groupId).memberType("OWNER").roleId(groupOwnerRole)
                .workingStart(start).workingEnd(oldWork.getWorkingEnd()).timeZoneId(group.timeZoneId())
                .workingStatus("WORKING").createdBy(actor.membershipId()).build());
        entityManager.flush();
        record(next, groupId, null, actor.membershipId(), "UPGRADE_TO_GROUP", null);
        return view(next);
    }
}
