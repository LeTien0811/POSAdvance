package com.posadvance.platform.membership.internal.accountstatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Action;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Command;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.LockedMember;
import com.posadvance.platform.membership.internal.accountstatus.MemberAccountStatusEngine.Result;

/** Unit test rào System Portal khóa/đình chỉ, engine thay bằng bản ghi command. */
class SystemMemberAccountStatusFacadeTest {

    /** Trạng thái đích mà engine giả lập sẽ đưa cho postLockGuard. */
    private String targetStatus = "ACTIVE";
    private String targetOrigin = null;

    private class RecordingEngine extends MemberAccountStatusEngine {
        final AtomicReference<Command> last = new AtomicReference<>();

        RecordingEngine() {
            super(null, null);
        }

        @Override
        public Result execute(Command cmd) {
            last.set(cmd);
            // Mô phỏng engine gọi guard sau khi khóa dòng Membership.
            cmd.postLockGuard().accept(new LockedMember(cmd.membershipId(), "subject-2",
                    "hai@example.test", "Le Hai", targetStatus, targetOrigin,
                    null, null, 1));
            return new Result(cmd.membershipId(), "UPDATED", "INACTIVE",
                    "ADMIN_LOCK", null, 2);
        }
    }

    private SystemMemberAccountStatusFacade facade(RecordingEngine engine, String scope,
            List<String> targetRoleIds, String roleCode) {
        var actor = new CurrentActorContext(scope, "subject-1", "actor-1", null,
                "SYSTEM_ADMIN");
        SystemRoleAssignmentApi assignments = (SystemRoleAssignmentApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {SystemRoleAssignmentApi.class},
                (proxy, method, args) -> "activeRoleIds".equals(method.getName())
                        ? targetRoleIds : null);
        BusinessRoleQueryApi roles = (BusinessRoleQueryApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {BusinessRoleQueryApi.class},
                (proxy, method, args) -> {
                    if ("detail".equals(method.getName())) {
                        var response = new BusinessRolesResponse();
                        response.setCode(roleCode);
                        return response;
                    }
                    return null;
                });
        return new SystemMemberAccountStatusFacade(engine, () -> actor, assignments, roles);
    }

    @Test
    void lockPassesNeutralCommandWithTrimmedReason() {
        var engine = new RecordingEngine();
        var result = facade(engine, "SYSTEM", List.of(), null)
                .lock("member-2", "  vi pham  ", 1L);
        assertEquals("UPDATED", result.outcome());
        assertEquals(Action.LOCK, engine.last.get().action());
        assertEquals("SYSTEM", engine.last.get().actorDomain());
        assertEquals("actor-1", engine.last.get().actorMembershipId());
        assertEquals("vi pham", engine.last.get().reason());
    }

    @Test
    void rejectsNonSystemSelfAndMissingReason() {
        var engine = new RecordingEngine();
        assertEquals("SYSTEM_PERMISSION_DENIED", assertThrows(BusinessException.class,
                () -> facade(engine, "MERCHANT", List.of(), null)
                        .lock("member-2", "ly do", 1L)).getErrorCode());
        assertEquals("MEMBER_SELF_ACTION_DENIED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .lock("actor-1", "ly do", 1L)).getErrorCode());
        assertEquals("MEMBER_SELF_ACTION_DENIED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .suspend("actor-1", "ly do",
                                Instant.now().plus(Duration.ofDays(1)), 1L)).getErrorCode());
        // Lý do bắt buộc kể cả khi hành động có thể thành no-op.
        assertEquals("MEMBER_REASON_REQUIRED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .unlock("member-2", "  ", 1L)).getErrorCode());
        assertEquals("MEMBER_REASON_REQUIRED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .lock("member-2", "x".repeat(501), 1L)).getErrorCode());
    }

    @Test
    void suspendValidatesUntil() {
        var engine = new RecordingEngine();
        assertEquals("MEMBER_SUSPEND_UNTIL_INVALID",
                assertThrows(BusinessException.class,
                        () -> facade(engine, "SYSTEM", List.of(), null)
                                .suspend("member-2", "ly do", null, 1L)).getErrorCode());
        assertEquals("MEMBER_SUSPEND_UNTIL_INVALID",
                assertThrows(BusinessException.class,
                        () -> facade(engine, "SYSTEM", List.of(), null)
                                .suspend("member-2", "ly do",
                                        Instant.now().minusSeconds(60), 1L)).getErrorCode());
        assertEquals("MEMBER_SUSPEND_UNTIL_INVALID",
                assertThrows(BusinessException.class,
                        () -> facade(engine, "SYSTEM", List.of(), null)
                                .suspend("member-2", "ly do",
                                        Instant.now().plus(Duration.ofDays(91)), 1L))
                        .getErrorCode());
    }

    @Test
    void guardBlocksLockAndSuspendOfActiveSystemAdmin() {
        var engine = new RecordingEngine();
        targetStatus = "ACTIVE";
        assertEquals("MEMBER_SYSTEM_ADMIN_PROTECTED",
                assertThrows(BusinessException.class,
                        () -> facade(engine, "SYSTEM", List.of("role-1"), "SYSTEM_ADMIN")
                                .lock("member-2", "ly do", 1L)).getErrorCode());
        assertEquals("MEMBER_SYSTEM_ADMIN_PROTECTED",
                assertThrows(BusinessException.class,
                        () -> facade(engine, "SYSTEM", List.of("role-1"), "SYSTEM_ADMIN")
                                .suspend("member-2", "ly do",
                                        Instant.now().plus(Duration.ofDays(1)), 1L))
                        .getErrorCode());
    }

    @Test
    void guardAllowsUnlockOfAdminLockedSystemAdmin() {
        var engine = new RecordingEngine();
        targetStatus = "INACTIVE";
        targetOrigin = "ADMIN_LOCK";
        var result = facade(engine, "SYSTEM", List.of("role-1"), "SYSTEM_ADMIN")
                .unlock("member-2", "mo khoa", 1L);
        assertEquals("UPDATED", result.outcome());
    }

    @Test
    void guardAllowsLockUpgradeOfInactiveSystemAdmin() {
        var engine = new RecordingEngine();
        targetStatus = "INACTIVE";
        targetOrigin = "LIFECYCLE";
        var result = facade(engine, "SYSTEM", List.of("role-1"), "SYSTEM_ADMIN")
                .lock("member-2", "nang muc khoa", 1L);
        assertEquals("UPDATED", result.outcome());
    }
}
