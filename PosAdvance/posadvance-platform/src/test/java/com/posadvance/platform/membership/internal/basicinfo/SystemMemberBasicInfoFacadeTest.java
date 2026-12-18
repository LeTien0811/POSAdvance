package com.posadvance.platform.membership.internal.basicinfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.posadvance.platform.authorization.api.dto.role.BusinessRolesResponse;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.memberRole.SystemRoleAssignmentApi;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.LockedMember;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.UpdateCommand;
import com.posadvance.platform.membership.internal.basicinfo.MemberBasicInfoEngine.UpdateResult;

/** Unit test rào System Portal MB-03, engine thay bằng bản ghi command. */
class SystemMemberBasicInfoFacadeTest {

    private static class RecordingEngine extends MemberBasicInfoEngine {
        final AtomicReference<UpdateCommand> last = new AtomicReference<>();

        RecordingEngine() {
            super(null, null);
        }

        @Override
        public UpdateResult update(UpdateCommand cmd) {
            last.set(cmd);
            // Mô phỏng engine gọi guard sau khi khóa dòng.
            cmd.postLockGuard().accept(new LockedMember(cmd.membershipId(), "subject-2",
                    "Cu", "Nguyen", null, "ACTIVE", 1));
            return new UpdateResult(cmd.membershipId(), 2, "UPDATED", "UNCHANGED", null);
        }
    }

    private SystemMemberBasicInfoFacade facade(RecordingEngine engine, String scope,
            List<String> targetRoleIds, String roleCode) {
        var actor = new CurrentActorContext(scope, "subject-1", "actor-1", null, "SYSTEM_ADMIN");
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
        return new SystemMemberBasicInfoFacade(engine, () -> actor, assignments, roles);
    }

    @Test
    void updatePassesNeutralCommandWithSystemDomain() {
        var engine = new RecordingEngine();
        var result = facade(engine, "SYSTEM", List.of(), null)
                .update("member-2", "Moi", "Tran", "0901234567", 1L, "  doi so  ");
        assertEquals("UPDATED", result.phoneStatus());
        assertEquals("SYSTEM", engine.last.get().actorDomain());
        assertEquals("actor-1", engine.last.get().actorMembershipId());
        assertEquals("doi so", engine.last.get().reason());
    }

    @Test
    void rejectsNonSystemSelfEditAndMissingReason() {
        var engine = new RecordingEngine();
        assertEquals("SYSTEM_PERMISSION_DENIED", assertThrows(BusinessException.class,
                () -> facade(engine, "MERCHANT", List.of(), null)
                        .update("member-2", "Moi", "Tran", null, 1L, "ly do")).getErrorCode());
        assertEquals("MEMBER_SELF_EDIT_DENIED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .update("actor-1", "Moi", "Tran", null, 1L, "ly do")).getErrorCode());
        assertEquals("MEMBER_REASON_REQUIRED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of(), null)
                        .update("member-2", "Moi", "Tran", null, 1L, "  ")).getErrorCode());
    }

    @Test
    void guardBlocksActiveSystemAdminTarget() {
        var engine = new RecordingEngine();
        assertEquals("MEMBER_SYSTEM_ADMIN_PROTECTED", assertThrows(BusinessException.class,
                () -> facade(engine, "SYSTEM", List.of("role-1"), "SYSTEM_ADMIN")
                        .update("member-2", "Moi", "Tran", null, 1L, "ly do")).getErrorCode());
    }
}
