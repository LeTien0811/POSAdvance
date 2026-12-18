package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.invitation.InvitationIdentityRules;
import com.posadvance.platform.membership.internal.accountstatus.AccountStatusGuard;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Chính sách đủ điều kiện nhận lời mời dùng chung cho tạo/gửi lại/Inspect/Accept.
 * Người chưa có tài khoản (không có Membership theo email chuẩn hoá) vẫn được mời;
 * không tự tạo Member/IAM identity và không tiết lộ tổ chức khác của người nhận.
 */
@Service
@RequiredArgsConstructor
public class InvitationRecipientEligibilityPolicy {
    private final MemberContextRepository members;
    private final MemberWorkingContextRepository workingContexts;

    private BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }

    /** Kiểm tra theo email lời mời trước khi persist/enqueue email. */
    public void requireEligibleByEmail(String email, String issuerSubject) {
        String normalized = InvitationIdentityRules.normalizedEmail(email);
        members.findByEmailIgnoreCase(normalized).ifPresent(member -> {
            if (issuerSubject != null && issuerSubject.equals(member.subject()))
                throw conflict("INVITATION_SELF_NOT_ALLOWED");
            requireEligible(member);
        });
    }

    /** Kiểm tra theo subject đã xác minh (Inspect/Accept). */
    public boolean eligibleBySubject(String subject) {
        try {
            members.findBySubject(subject).ifPresent(this::requireEligible);
            return true;
        } catch (BusinessException ex) {
            return false;
        }
    }

    public void requireEligible(Membership member) {
        if (!workingContexts.findByMemberIdAndWorkingStatusIn(member.membershipId(),
                List.of("PENDING", "WORKING")).isEmpty())
            throw conflict("MEMBER_ALREADY_WORKING");
        if (members.hasUnreconciledLegacyWork(member.membershipId()))
            throw conflict("LEGACY_WORK_RECONCILIATION_REQUIRED");
        if (AccountStatusGuard.isAdminLocked(member)) {
            // Khóa bởi admin: lời mời không bao giờ tự mở khóa được.
            throw AccountStatusGuard.accountLocked();
        }
        if ("SUSPENDED".equals(member.status())) {
            throw AccountStatusGuard.accountSuspended(member.suspendedUntil());
        }
        if ("INACTIVE".equals(member.status())) {
            if (!"WORK_ENDED".equals(member.statusReason())) throw conflict("MEMBER_RESTRICTED");
        } else if (!"ACTIVE".equals(member.status())) {
            throw conflict("MEMBER_RESTRICTED");
        }
    }
}
