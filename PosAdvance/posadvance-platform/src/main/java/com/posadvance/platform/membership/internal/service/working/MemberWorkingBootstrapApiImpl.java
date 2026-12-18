package com.posadvance.platform.membership.internal.service.working;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.entity.MemberWorkingHistory;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingHistoryRepository;
import com.posadvance.platform.merchant.api.dto.CreateOutboxEventCommand;
import com.posadvance.platform.merchant.api.merchant.MerchantOutboxApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberWorkingBootstrapApiImpl implements MemberWorkingBootstrapApi {
    private final MemberContextRepository members;
    private final MemberWorkingContextRepository workings;
    private final MemberWorkingHistoryRepository histories;
    private final MerchantWriteApi merchantWriter;
    private final MerchantQueryApi merchants;
    private final ObjectProvider<GroupWriteApi> groupWriter;
    private final BusinessRoleQueryApi roles;
    private final NativeIdentityFenceApi identityFence;
    private final EntityManager entityManager;
    private final ObjectMapper mapper;
    private final MerchantStoreAssignmentApi bindings;
    private final MerchantOutboxApi outbox;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkingContextView initializeGroupOwner(String memberId, String groupId) {
        SecurityUtils.requireVerifiedEmail();
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        identityFence.requireHeld(subject);
        var group = groupWriter.getObject().requireCreatedForSetup(groupId, memberId);
        var member = members.lockMember(memberId, subject).orElseThrow(this::denied);
        entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(member.status()) || members.hasUnreconciledLegacyWork(memberId)
                || !workings.findByMemberIdAndWorkingStatusIn(memberId, List.of("PENDING", "WORKING")).isEmpty()) {
            throw new BusinessException("WORKING_CONFLICT", HttpStatus.CONFLICT);
        }
        String role = roles.lockSystemGroupOwnerRoleForSetup();
        LocalDate start = LocalDate.now(ZoneId.of(group.timeZoneId()));
        var work = workings.save(MemberWorkingContext.builder().memberId(memberId).workingSpaceId(groupId)
                .workingScope("GROUP").memberType("OWNER").roleId(role).workingStart(start)
                .timeZoneId(group.timeZoneId()).workingStatus("WORKING").createdBy(memberId).build());
        entityManager.flush();
        var view = new WorkingContextView(work.getWorkingId(), memberId, groupId, "GROUP", "OWNER", role,
                start, null, group.timeZoneId(), "WORKING", work.getVersion());
        try {
            histories.save(MemberWorkingHistory.builder().workingId(work.getWorkingId()).memberId(memberId)
                    .workingSpaceId(groupId).workingScope("GROUP").groupId(groupId).action("BOOTSTRAP")
                    .afterSnapshot(mapper.writeValueAsString(view)).changedBy(memberId).build());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("WORKING_HISTORY_SERIALIZATION_FAILED", ex);
        }
        return view;
    }

    private BusinessException denied() {
        return new BusinessException("MERCHANT_OWNER_BOOTSTRAP_DENIED", HttpStatus.FORBIDDEN);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkingContextView initializeMerchantOwner(String memberId, String merchantId) {
        SecurityUtils.requireVerifiedEmail();
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        if (memberId == null || merchantId == null)
            throw denied();
        identityFence.requireHeld(subject);
        merchantWriter.requireCreatedForBootstrap(merchantId, subject);
        merchants.lockActiveMerchant(merchantId);
        var member = members.lockMember(memberId, subject).orElseThrow(this::denied);
        entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(member.status()))
            throw denied();
        if (members.hasUnreconciledLegacyWork(memberId))
            throw denied();
        if (!workings.findByMemberIdAndWorkingStatusIn(memberId, List.of("PENDING", "WORKING")).isEmpty()) {
            throw new BusinessException("WORKING_CONFLICT", HttpStatus.CONFLICT);
        }
        String zone = merchants.findMerchantTimeZone(merchantId).orElseThrow(this::denied);
        LocalDate start;
        try {
            start = LocalDate.now(ZoneId.of(zone));
        } catch (DateTimeException ex) {
            throw new BusinessException("MERCHANT_TIME_ZONE_INVALID", HttpStatus.CONFLICT);
        }
        String roleId = roles.lockSystemMerchantOwnerRole();
        var work = workings.save(MemberWorkingContext.builder().memberId(memberId).workingSpaceId(merchantId)
                .workingScope("MERCHANT").memberType("OWNER").roleId(roleId).workingStart(start)
                .timeZoneId(zone).workingStatus("WORKING").createdBy(memberId).build());
        entityManager.flush();
        var view = new WorkingContextView(work.getWorkingId(), memberId, merchantId, "MERCHANT", "OWNER", roleId,
                start, null, zone, "WORKING", work.getVersion());
        try {
            histories.save(MemberWorkingHistory.builder().workingId(work.getWorkingId()).memberId(memberId)
                    .workingSpaceId(merchantId).workingScope("MERCHANT").merchantId(merchantId)
                    .action("BOOTSTRAP").afterSnapshot(mapper.writeValueAsString(view)).changedBy(memberId).build());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("WORKING_HISTORY_SERIALIZATION_FAILED", ex);
        }
        return view;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkingContextView requireBootstrapOwner(String merchantId, String workingId) {
        SecurityUtils.requireVerifiedEmail();

        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();

        identityFence.requireHeld(subject);
        merchantWriter.requireCreatedForBootstrap(merchantId, subject);

        merchants.lockActiveMerchant(merchantId);
        var observed = workings.findByWorkingId(workingId).orElseThrow(this::denied);
        var member = members.lockMember(observed.getMemberId(), subject).orElseThrow(this::denied);

        entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
        var work = workings.lockById(workingId).orElseThrow(this::denied);
        entityManager.refresh(work, LockModeType.PESSIMISTIC_WRITE);
        if (!"ACTIVE".equals(member.status()) || !"OWNER".equals(work.getMemberType())
                || !"WORKING".equals(work.getWorkingStatus()) || !member.membershipId().equals(work.getMemberId())) {
            throw denied();
        }
        if ("GROUP".equals(work.getWorkingScope())) {
            String groupId = work.getWorkingSpaceId();
            groupWriter.getObject().requireCreatedForSetup(groupId, member.membershipId());
            if (merchants.findGroupId(merchantId).filter(groupId::equals).isEmpty()
                    || !roles.lockSystemGroupOwnerRole().equals(work.getRoleId()))
                throw denied();
        } else if (!"MERCHANT".equals(work.getWorkingScope()) || !merchantId.equals(work.getWorkingSpaceId())
                || !roles.lockSystemMerchantOwnerRole().equals(work.getRoleId())) {
            throw denied();
        }
        return new WorkingContextView(work.getWorkingId(), work.getMemberId(), work.getWorkingSpaceId(),
                work.getWorkingScope(), work.getMemberType(), work.getRoleId(), work.getWorkingStart(),
                work.getWorkingEnd(), work.getTimeZoneId(), work.getWorkingStatus(), work.getVersion());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueBootstrapIdentity(String merchantId, String workingId) {
        var work = requireBootstrapOwner(merchantId, workingId);
        if (!"MERCHANT".equals(work.scope()))
            throw denied();
        if (bindings.findActiveAssignmentsForMerchant(merchantId).isEmpty() || work.version() == null)
            throw denied();
        String eventId = java.util.UUID.nameUUIDFromBytes(("merchant-owner:" + workingId)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        if (outbox.findPayload(eventId).isPresent())
            return;
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        var now = java.time.Instant.now();
        String type = "IDENTITY_ROLE_ASSIGNMENT_REQUESTED";
        var payload = java.util.Map.<String, Object>of("eventId", eventId, "eventType", type, "eventVersion", 1,
                "occurredAt", java.util.Date.from(now), "source", "MERCHANT_SERVICE", "correlationId", workingId,
                "data", java.util.Map.of("keycloakUserId", subject, "role", "MERCHANT_OWNER"));
        outbox.append(new CreateOutboxEventCommand(eventId, type, 1, 1,
                "MERCHANT_SERVICE", "MERCHANT_MEMBERSHIP", workingId, work.version(),
                "identity.role-assignment.requested.v1", workingId,
                java.time.LocalDateTime.ofInstant(now, java.time.ZoneOffset.UTC), null, payload));
    }
}
