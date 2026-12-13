package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.NotificationApi;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.NotificationSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
class WorkingProgressNotification implements NotificationSource {
    private final MemberWorkingContextRepository workings;
    private final MemberContextRepository members;
    private final MemberContextApi contexts;
    private final ScopedPermissionApi permissions;
    private final OrganizationBranchApi branches;
    private final com.posadvance.platform.group.api.GroupQueryApi groups;
    private final NotificationApi notifications;

    @Override
    public SourceKind kind() {
        return SourceKind.WORKING_PROGRESS;
    }

    OrganizationBranchApi.Branch branch(MemberWorkingContext work) {
        return switch (work.getWorkingScope()) {
            case "MERCHANT" -> branches.findActiveMerchantBranch(work.getWorkingSpaceId()).orElseThrow(this::denied);
            case "STORE" -> branches.findActiveStoreBranch(work.getWorkingSpaceId()).orElseThrow(this::denied);
            case "GROUP" -> groups.findById(work.getWorkingSpaceId())
                    .filter(group -> "ACTIVE".equals(group.status()))
                    .map(group -> new OrganizationBranchApi.Branch(group.groupId(), null, null)).orElseThrow(this::denied);
            default -> throw denied();
        };
    }

    private LocalDate milestone(MemberWorkingContext work) {
        if (work.getWorkingEnd() == null || !work.getWorkingEnd().isAfter(work.getWorkingStart())) throw denied();
        long days = ChronoUnit.DAYS.between(work.getWorkingStart(), work.getWorkingEnd());
        return work.getWorkingStart().plusDays((days * 7 + 9) / 10);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueueMember(String workingId) {
        var work = workings.lockById(workingId).orElseThrow(this::denied);
        var branch = branch(work);
        notifications.enqueue(new SendMailCommand(new SourceReference(kind(), workingId, "70"),
                new RecipientReference(RecipientKind.MEMBER, work.getMemberId()), TemplateKey.WORKING_PROGRESS,
                branch.merchantId(), branch.storeId(), branch.merchantId() == null ? branch.groupId() : null));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueueDigest(String groupId, String merchantId, String storeId, String managerId, LocalDate date, String zone) {
        // Khóa recipient để hai replica không tạo đồng thời cùng command.
        var manager = members.findById(managerId).orElseThrow(this::denied);
        members.lockMember(managerId, manager.subject()).orElseThrow(this::denied);
        notifications.enqueue(new SendMailCommand(new SourceReference(kind(), managerId, date + "|" + zone),
                new RecipientReference(RecipientKind.APPROVER, managerId), TemplateKey.WORKING_MANAGER_DIGEST,
                merchantId, storeId, groupId));
    }

    @Override
    public Content resolve(SendMailCommand command) {
        if (command.template() == TemplateKey.WORKING_PROGRESS && command.recipient().kind() == RecipientKind.MEMBER) {
            var work = workings.findByWorkingId(command.source().id()).orElseThrow(this::denied);
            var branch = branch(work);
            LocalDate today = LocalDate.now(ZoneId.of(work.getTimeZoneId()));
            if (!"70".equals(command.source().revision()) || !work.getMemberId().equals(command.recipient().id())
                    || !"WORKING".equals(work.getWorkingStatus()) || today.isBefore(milestone(work))
                    || !today.isBefore(work.getWorkingEnd()) || !Objects.equals(branch.merchantId(), command.merchantId())
                    || !Objects.equals(branch.storeId(), command.storeId())
                    || !Objects.equals(branch.merchantId() == null ? branch.groupId() : null, command.groupId())) throw denied();
            var member = members.findById(work.getMemberId()).orElseThrow(this::denied);
            if (!"ACTIVE".equals(member.status()) || member.email() == null || member.email().isBlank()) throw denied();
            return new Content(member.email(), Map.of("sourceReference", work.getWorkingId(),
                    "message", "Kỳ làm việc đã qua mốc 70% và kết thúc vào " + work.getWorkingEnd() + "."), null);
        }
        if (command.template() != TemplateKey.WORKING_MANAGER_DIGEST || command.recipient().kind() != RecipientKind.APPROVER
                || !command.source().id().equals(command.recipient().id())) throw denied();
        var revision = command.source().revision().split("\\|", 2);
        if (revision.length != 2) throw denied();
        var date = LocalDate.parse(revision[0]);
        var zone = ZoneId.of(revision[1]);
        var actor = recipients(command.groupId(), command.merchantId(), command.storeId()).stream()
                .filter(candidate -> command.recipient().id().equals(candidate.membershipId()))
                .filter(candidate -> permissions.allowed(candidate, WorkingRenewalService.MANAGE)).findFirst().orElseThrow(this::denied);
        String email = contexts.findWorkflowContactEmail(actor).orElseThrow(this::denied);
        long count = countMilestones(command.groupId(), command.merchantId(), command.storeId(), date, zone.getId(), actor.membershipId());
        if (count == 0) throw denied();
        return new Content(email, Map.of("sourceReference", date.toString(),
                "message", count + " kỳ làm việc đã qua mốc 70% vào ngày " + date + " trong phạm vi quản lý."),
                null);
    }

    java.util.List<com.posadvance.platform.common.context.CurrentActorContext> recipients(String groupId, String merchantId, String storeId) {
        return groupId == null ? contexts.findWorkflowMembers(merchantId, storeId) : contexts.findGroupWorkflowMembers(groupId);
    }

    long countMilestones(String groupId, String merchantId, String storeId, LocalDate day, String zone, String managerId) {
        String scope = groupId != null ? "GROUP" : storeId == null ? "MERCHANT" : "STORE";
        String place = groupId != null ? groupId : storeId == null ? merchantId : storeId;
        var candidates = workings.findByWorkingScopeAndWorkingSpaceIdAndWorkingStatus(scope, place, "WORKING");
        return candidates.stream().filter(work -> work.getWorkingEnd() != null && zone.equals(work.getTimeZoneId())
                && !managerId.equals(work.getMemberId()) && milestone(work).equals(day)).count();
    }

    LocalDate milestoneDate(MemberWorkingContext work) {
        return milestone(work);
    }

    private BusinessException denied() {
        return new BusinessException("WORKING_NOTIFICATION_SOURCE_CHANGED", HttpStatus.CONFLICT);
    }
}
