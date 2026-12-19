package com.posadvance.platform.membership.internal.passwordreset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.membership.internal.passwordreset.KeycloakPasswordResetPort.Portal;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.Command;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.LockedMember;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.Result;

/** Unit test rào System Portal reset mật khẩu, engine thay bằng bản ghi command. */
class SystemMemberPasswordResetFacadeTest {

    private String targetStatus = "ACTIVE";
    private boolean assignmentsFail;
    private boolean rolesFail;

    private class RecordingEngine extends MemberPasswordResetEngine {
        final AtomicReference<Command> last = new AtomicReference<>();

        RecordingEngine() {
            super(null, null, null);
        }

        @Override
        public Result execute(Command cmd) {
            last.set(cmd);
            // Mô phỏng engine gọi guard sau khi khóa dòng Membership;
            // đích không ACTIVE engine thật trả 409 ở bước kế tiếp.
            cmd.postLockGuard().accept(new LockedMember(cmd.membershipId(),
                    "subject-2", "hai@example.test", targetStatus));
            if (!"ACTIVE".equals(targetStatus)) {
                throw new BusinessException("MEMBER_STATUS_CONFLICT",
                        HttpStatus.CONFLICT, "MEMBER_STATUS_CONFLICT");
            }
            return new Result("RESET_EMAIL_SENT", "ha•••@example.test",
                    Instant.parse("2026-12-19T01:00:00Z"));
        }
    }

    private SystemMemberPasswordResetFacade facade(RecordingEngine engine,
            String scope, List<String> targetRoleIds, String roleCode) {
        var actor = new CurrentActorContext(scope, "subject-1", "actor-1", null,
                "SYSTEM_ADMIN");
        SystemRoleAssignmentApi assignments = proxy(SystemRoleAssignmentApi.class,
                (method, args) -> {
                    if (assignmentsFail) {
                        throw new IllegalStateException("assignment down");
                    }
                    return "activeRoleIds".equals(method) ? targetRoleIds : null;
                });
        BusinessRoleQueryApi roles = proxy(BusinessRoleQueryApi.class,
                (method, args) -> {
                    if (rolesFail) {
                        throw new IllegalStateException("role down");
                    }
                    if ("detail".equals(method)) {
                        var response = new BusinessRolesResponse();
                        response.setCode(roleCode);
                        return response;
                    }
                    return null;
                });
        return new SystemMemberPasswordResetFacade(engine, () -> actor,
                assignments, roles);
    }

    private interface Handler {
        Object handle(String method, Object[] args);
    }

    @SuppressWarnings("unchecked")
    private <T> T proxy(Class<T> type, Handler handler) {
        return (T) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] { type },
                (p, method, args) -> handler.handle(method.getName(), args));
    }

    @Test
    void resetPassesSystemCommandWithTrimmedReason() {
        var engine = new RecordingEngine();
        var result = facade(engine, "SYSTEM", List.of("role-2"), "SYSTEM_AUDITOR")
                .reset("member-2", "  quen mat khau  ");
        assertEquals("RESET_EMAIL_SENT", result.status());
        assertEquals("SYSTEM", engine.last.get().actorDomain());
        assertEquals("actor-1", engine.last.get().actorMembershipId());
        assertEquals("quen mat khau", engine.last.get().reason());
        assertEquals(Portal.SYSTEM, engine.last.get().portal());
    }

    @Test
    void rejectsNonSystemSelfAndBadReason() {
        var engine = new RecordingEngine();
        assertEquals("SYSTEM_PERMISSION_DENIED", assertThrows(BusinessException.class,
                () -> facade(engine, "MERCHANT", List.of(), null)
                        .reset("member-2", "ly do")).getErrorCode());
        BusinessException self = assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .reset("actor-1", "ly do"));
        assertEquals("MEMBER_SELF_ACTION_DENIED", self.getErrorCode());
        assertEquals(HttpStatus.FORBIDDEN, self.getStatus());
        assertEquals("MEMBER_REASON_REQUIRED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .reset("member-2", "   ")).getErrorCode());
        assertEquals("MEMBER_REASON_REQUIRED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .reset("member-2", "x".repeat(501))).getErrorCode());
    }

    @Test
    void activeSystemAdminTargetProtectedFailClosed() {
        var engine = new RecordingEngine();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of("role-9"), "SYSTEM_ADMIN")
                        .reset("member-2", "ly do"));
        assertEquals("MEMBER_SYSTEM_ADMIN_PROTECTED", ex.getErrorCode());
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());

        rolesFail = true;
        assertEquals("MEMBER_SYSTEM_ADMIN_PROTECTED",
                assertThrows(BusinessException.class,
                        () -> facade(engine, "SYSTEM", List.of("role-9"), null)
                                .reset("member-2", "ly do")).getErrorCode());
        rolesFail = false;
        assignmentsFail = true;
        assertEquals("MEMBER_SYSTEM_ADMIN_PROTECTED",
                assertThrows(BusinessException.class,
                        () -> facade(engine, "SYSTEM", List.of(), null)
                                .reset("member-2", "ly do")).getErrorCode());
    }

    @Test
    void nonActiveTargetIsConflictNotProtected() {
        targetStatus = "SUSPENDED";
        var engine = new RecordingEngine();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of("role-9"), "SYSTEM_ADMIN")
                        .reset("member-2", "ly do"));
        assertEquals("MEMBER_STATUS_CONFLICT", ex.getErrorCode());
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
    }
}
