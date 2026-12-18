package com.posadvance.platform.membership.internal.basicinfo;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.LockedMember;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.MemberDetail;

import lombok.RequiredArgsConstructor;

/**
 * Luật System Portal cho sửa thông tin cơ bản member (MB-03): actor scope
 * SYSTEM, không tự sửa qua quản trị, lý do bắt buộc, đích SYSTEM_ADMIN đang
 * ACTIVE được bảo vệ. Logic kỹ thuật nằm ở MemberBasicInfoEngine.
 */
@Component
@RequiredArgsConstructor
public class SystemMemberBasicInfoFacade {

    static final int MAX_REASON_LENGTH = 500;

    private final MemberBasicInfoEngine engine;
    private final CurrentActorContextProvider actors;
    private final SystemRoleAssignmentApi assignments;
    private final BusinessRoleQueryApi roles;

    public MemberDetail detail(String membershipId) {
        requireSystemActor();
        return engine.detail(membershipId);
    }


    public MemberBasicInfoEngine.UpdateResult update(String membershipId,
            String firstName, String lastName, String phone, Long expectedVersion,
            String reason) {
        var actor = requireSystemActor();
        requireNotSelf(actor, membershipId);
        String checkedReason = requireReason(reason);
        return engine.update(new MemberBasicInfoEngine.UpdateCommand(
                membershipId, "SYSTEM", actor.membershipId(), firstName, lastName, phone,
                expectedVersion, checkedReason, this::guardNotSystemAdmin));
    }


    public MemberBasicInfoEngine.RetryResult retry(String membershipId,
            Long expectedNameChangeSeq, String reason) {
        var actor = requireSystemActor();
        requireNotSelf(actor, membershipId);
        String checkedReason = requireReason(reason);
        return engine.retry(new MemberBasicInfoEngine.RetryCommand(
                membershipId, "SYSTEM", actor.membershipId(), expectedNameChangeSeq,
                checkedReason, this::guardNotSystemAdmin));
    }


    private CurrentActorContext requireSystemActor() {
        var actor = actors.current();
        if (actor == null || !"SYSTEM".equals(actor.membershipScope())
                || actor.membershipId() == null) {
            throw new BusinessException("SYSTEM_PERMISSION_DENIED", HttpStatus.FORBIDDEN,
                    "SYSTEM_PERMISSION_DENIED");
        }
        return actor;
    }

    private String requireReason(String reason) {
        String trimmed = reason == null ? null : reason.trim();
        if (trimmed == null || trimmed.isEmpty() || trimmed.length() > MAX_REASON_LENGTH) {
            throw MemberBasicInfoEngine.error("MEMBER_REASON_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private void requireNotSelf(CurrentActorContext actor, String membershipId) {
        if (actor.membershipId().equals(membershipId)) {
            throw MemberBasicInfoEngine.error("MEMBER_SELF_EDIT_DENIED", HttpStatus.FORBIDDEN);
        }
    }

    /** Guard chạy sau khi khóa Membership: đích SYSTEM_ADMIN ACTIVE thì chặn. */
    private void guardNotSystemAdmin(LockedMember target) {
        for (String roleId : assignments.activeRoleIds(target.membershipId())) {
            String code;
            try {
                code = roles.detail(roleId).getCode();
            } catch (RuntimeException ex) {
                // Không xác định được role đang ACTIVE: fail-closed.
                throw MemberBasicInfoEngine.error("MEMBER_SYSTEM_ADMIN_PROTECTED",
                        HttpStatus.FORBIDDEN);
            }
            if ("SYSTEM_ADMIN".equals(code)) {
                throw MemberBasicInfoEngine.error("MEMBER_SYSTEM_ADMIN_PROTECTED",
                        HttpStatus.FORBIDDEN);
            }
        }
    }
}
