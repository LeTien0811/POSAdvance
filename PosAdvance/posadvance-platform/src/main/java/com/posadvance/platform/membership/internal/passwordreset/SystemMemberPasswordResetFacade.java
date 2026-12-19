package com.posadvance.platform.membership.internal.passwordreset;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.membership.internal.passwordreset.KeycloakPasswordResetPort.Portal;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.Command;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.LockedMember;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.Result;

import lombok.RequiredArgsConstructor;

/**
 * Luật System Portal cho đặt lại mật khẩu member (commit 2/3): actor
 * scope SYSTEM, không tự reset chính mình, lý do bắt buộc 1..500,
 * đích SYSTEM_ADMIN đang ACTIVE được bảo vệ (guard chạy dưới khóa
 * dòng Membership, mẫu MB-03/khóa-đình chỉ, fail-closed khi không xác
 * định được role). Quyền endpoint do @RequirePermission ở controller
 * ép (SYSTEM_MEMBER_PASSWORD_RESET); cơ chế claim/cooldown/audit nằm
 * ở MemberPasswordResetEngine để Merchant Portal sau này tái dùng với
 * facade riêng.
 */
@Component
@RequiredArgsConstructor
public class SystemMemberPasswordResetFacade {

    private final MemberPasswordResetEngine engine;
    private final CurrentActorContextProvider actors;
    private final SystemRoleAssignmentApi assignments;
    private final BusinessRoleQueryApi roles;

    public Result reset(String membershipId, String reason) {
        var actor = requireSystemActor();
        if (actor.membershipId().equals(membershipId)) {
            throw MemberPasswordResetEngine.error("MEMBER_SELF_ACTION_DENIED",
                    HttpStatus.FORBIDDEN);
        }
        String checkedReason = MemberPasswordResetEngine.requireReason(reason);
        return engine.execute(new Command(membershipId, "SYSTEM",
                actor.membershipId(), checkedReason, Portal.SYSTEM,
                this::guardNotActiveSystemAdmin));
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
     * Guard sau khi khóa Membership: chỉ chặn đích SYSTEM_ADMIN đang
     * ACTIVE (đích không ACTIVE engine trả 409 ở bước sau). Không xác
     * định được assignment/role đang ACTIVE thì fail-closed như MB-03.
     */
    private void guardNotActiveSystemAdmin(LockedMember target) {
        if (!"ACTIVE".equals(target.status())) {
            return;
        }
        try {
            for (String roleId : assignments.activeRoleIds(target.membershipId())) {
                if ("SYSTEM_ADMIN".equals(roles.detail(roleId).getCode())) {
                    throw MemberPasswordResetEngine.error(
                            "MEMBER_SYSTEM_ADMIN_PROTECTED", HttpStatus.FORBIDDEN);
                }
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw MemberPasswordResetEngine.error("MEMBER_SYSTEM_ADMIN_PROTECTED",
                    HttpStatus.FORBIDDEN);
        }
    }
}
