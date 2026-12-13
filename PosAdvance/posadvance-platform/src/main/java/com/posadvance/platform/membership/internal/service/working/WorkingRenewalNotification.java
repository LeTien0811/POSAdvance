package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.entity.MemberWorkingRenewal;
import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingRenewalRepository;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
import com.posadvance.platform.notification.api.NotificationApi;
import com.posadvance.platform.notification.api.NotificationApi.*;
import com.posadvance.platform.notification.api.NotificationSource;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
class WorkingRenewalNotification implements NotificationSource {
    private final MemberWorkingRenewalRepository rows;
    private final MemberContextRepository members;
    private final WorkingRenewalService renewals;
    private final WorkingProgressNotification branchLookup;
    private final NotificationApi outbox;

    @Override
    public SourceKind kind() {
        return SourceKind.WORKING_RENEWAL;
    }

    private SendMailCommand signatureCommand(MemberWorkingRenewal renewal) {
        if (renewal.getStatus() != WorkingRenewalStatus.PENDING_SIGNATURE || renewal.getContentHash() == null) {
            throw unavailable();
        }
        var branch = branchLookup.branch(renewals.source(renewal));
        return new SendMailCommand(new SourceReference(kind(), renewal.getRenewalId(), renewal.getContentHash()),
                new RecipientReference(RecipientKind.MEMBER, renewal.getMemberId()),
                TemplateKey.WORKING_RENEWAL_SIGNATURE, branch.merchantId(), branch.storeId(),
                branch.merchantId() == null ? branch.groupId() : null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void enqueueSignature(String id) {
        var renewal = rows.lockById(id).orElseThrow(this::unavailable);
        if (renewal.getStatus() == WorkingRenewalStatus.PENDING_SIGNATURE) outbox.enqueue(signatureCommand(renewal));
    }

    /** Thư đính chính khi thư ký gia hạn đã gửi mà renewal bị hủy (DEC-01). */
    @Override
    public java.util.Optional<SendMailCommand> correctionCommand(SendMailCommand original) {
        var renewal = renewals.find(original.source().id());
        if (renewal.getStatus() != WorkingRenewalStatus.CANCELLED || renewal.getContentHash() == null) {
            return java.util.Optional.empty();
        }
        var branch = branchLookup.branch(renewals.source(renewal));
        return java.util.Optional.of(new SendMailCommand(
                new SourceReference(kind(), renewal.getRenewalId(), "CANCELLED:" + renewal.getContentHash()),
                new RecipientReference(RecipientKind.MEMBER, renewal.getMemberId()),
                TemplateKey.WORKING_RENEWAL_CANCELLED, branch.merchantId(), branch.storeId(),
                branch.merchantId() == null ? branch.groupId() : null));
    }

    private SendMailCommand cancellationCommand(MemberWorkingRenewal renewal) {
        if (renewal.getStatus() != WorkingRenewalStatus.CANCELLED || renewal.getContentHash() == null) {
            throw unavailable();
        }
        var branch = branchLookup.branch(renewals.source(renewal));
        return new SendMailCommand(
                new SourceReference(kind(), renewal.getRenewalId(), "CANCELLED:" + renewal.getContentHash()),
                new RecipientReference(RecipientKind.MEMBER, renewal.getMemberId()),
                TemplateKey.WORKING_RENEWAL_CANCELLED, branch.merchantId(), branch.storeId(),
                branch.merchantId() == null ? branch.groupId() : null);
    }

    @Override
    public Content resolve(SendMailCommand command) {
        var renewal = renewals.find(command.source().id());
        boolean cancellation = command.template() == TemplateKey.WORKING_RENEWAL_CANCELLED;
        if (cancellation ? !cancellationCommand(renewal).equals(command)
                : !signatureCommand(renewal).equals(command)) throw unavailable();
        var member = members.findById(renewal.getMemberId()).orElseThrow(this::unavailable);
        if (!("ACTIVE".equals(member.status())
                || ("INACTIVE".equals(member.status()) && "WORK_ENDED".equals(member.statusReason())))
                || member.email() == null || member.email().isBlank()) throw unavailable();
        String message = cancellation
                ? "Đề nghị gia hạn kỳ làm việc đã bị hủy. Lý do: "
                        + (renewal.getCancellationReason() == null ? "không ghi rõ" : renewal.getCancellationReason())
                        + ". Liên kết/xác nhận cũ không còn hiệu lực."
                : "Có đề nghị gia hạn kỳ làm việc chờ bạn xác nhận. Đăng nhập PosAdvance để xem nội dung.";
        return new Content(member.email(), Map.of("sourceReference", renewal.getRenewalId(),
                "message", message), null);
    }

    private BusinessException unavailable() {
        return new BusinessException("RENEWAL_SIGNATURE_NOTIFICATION_UNAVAILABLE", HttpStatus.CONFLICT);
    }
}
