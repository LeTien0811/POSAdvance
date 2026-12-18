package com.posadvance.platform.membership.internal.accountstatus;

import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Action;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Command;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.LockedMember;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Result;

import lombok.RequiredArgsConstructor;

/**
 * Luật System Portal cho khóa/đình chỉ member (commit 2/4): actor scope
 * SYSTEM, không tự khóa/đình chỉ chính mình, lý do bắt buộc kể cả khi
 * hành động sẽ thành no-op, SYSTEM_ADMIN đang ACTIVE được bảo vệ khỏi
 * khóa/đình chỉ (guard chạy dưới khóa dòng Membership, mẫu MB-03).
 * Mở khóa/gỡ đình chỉ và nâng mức member không còn ACTIVE không bị
 * guard này chặn, nếu không SYSTEM_ADMIN đã bị khóa sẽ không mở lại
 * được. Quyền endpoint do @RequirePermission ở controller ép
 * (SYSTEM_MEMBER_MANAGE cho khóa/mở, SYSTEM_MEMBER_SUSPEND cho đình
 * chỉ/gỡ); logic kỹ thuật nằm ở MemberAccountStatusEngine.
 */
@Component
@RequiredArgsConstructor
public class SystemMemberAccountStatusFacade {

    private final MemberAccountStatusEngine engine;
    private final CurrentActorContextProvider actors;
    private final SystemRoleAssignmentApi assignments;
    private final BusinessRoleQueryApi roles;

    public Result lock(String membershipId, String reason, Long expectedVersion) {
        return execute(Action.LOCK, membershipId, reason, null, expectedVersion);
    }

    public Result unlock(String membershipId, String reason, Long expectedVersion) {
        return execute(Action.UNLOCK, membershipId, reason, null, expectedVersion);
    }

    public Result suspend(String membershipId, String reason, Instant suspendedUntil,
            Long expectedVersion) {
        return execute(Action.SUSPEND, membershipId, reason, suspendedUntil, expectedVersion);
    }

    public Result unsuspend(String membershipId, String reason, Long expectedVersion) {
        return execute(Action.UNSUSPEND, membershipId, reason, null, expectedVersion);
    }

    private Result execute(Action action, String membershipId, String reason,
            Instant suspendedUntil, Long expectedVersion) {
        var actor = requireSystemActor();
        if (actor.membershipId().equals(membershipId)) {
            throw MemberAccountStatusEngine.error("MEMBER_SELF_ACTION_DENIED",
                    HttpStatus.FORBIDDEN);
        }
        String checkedReason = MemberAccountStatusEngine.requireReason(reason);
        if (action == Action.SUSPEND) {
            MemberAccountStatusEngine.requireSuspendedUntil(suspendedUntil, Instant.now());
        }
        return engine.execute(new Command(membershipId, action, "SYSTEM",
                actor.membershipId(), checkedReason, suspendedUntil, expectedVersion,
                target -> guardNotActiveSystemAdmin(action, target)));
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

    /**
     * Guard sau khi khóa Membership: chỉ chặn khóa/đình chỉ đích
     * SYSTEM_ADMIN đang ACTIVE. Không xác định được role đang ACTIVE
     * thì fail-closed như MB-03.
     */
    private void guardNotActiveSystemAdmin(Action action, LockedMember target) {
        if (action != Action.LOCK && action != Action.SUSPEND) {
            return;
        }
        if (!"ACTIVE".equals(target.status())) {
            return;
        }
        for (String roleId : assignments.activeRoleIds(target.membershipId())) {
            String code;
            try {
                code = roles.detail(roleId).getCode();
            } catch (RuntimeException ex) {
                throw MemberAccountStatusEngine.error("MEMBER_SYSTEM_ADMIN_PROTECTED",
                        HttpStatus.FORBIDDEN);
            }
            if ("SYSTEM_ADMIN".equals(code)) {
                throw MemberAccountStatusEngine.error("MEMBER_SYSTEM_ADMIN_PROTECTED",
                        HttpStatus.FORBIDDEN);
            }
        }
    }
}
