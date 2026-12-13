package com.posadvance.platform.authorization.internal.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.internal.repository.role.BusinessRoleRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/**
 * Thay thế ScopedPermissionAdapterContractTest cũ (adapter và
 * MembershipAuthorityApi.Facts không còn tồn tại trong main). Giữ nguyên ý định
 * kiểm chứng trên implementation thật ScopedPermissionApiImpl: chỉ ALLOW khi
 * actor phân giải lại được, kỳ WORKING và Role khớp, Role ACTIVE đúng chủ sở
 * hữu và permission nằm trong tập quyền hiệu lực; mọi thiếu hụt đều DENY.
 * Chỉ là test source, chưa chạy (NOT_RUN).
 */
class ScopedPermissionApiImplTest {

    private final MemberContextApi memberContext = mock(MemberContextApi.class);
    private final PermissionQueryApi permissions = mock(PermissionQueryApi.class);
    private final BusinessRoleRepository roles = mock(BusinessRoleRepository.class);
    private final OrganizationBranchApi branches = mock(OrganizationBranchApi.class);
    private final ScopedPermissionApiImpl port = new ScopedPermissionApiImpl(
            memberContext, permissions, roles, branches, new RbacPolicy());

    private final CurrentActorContext actor = new CurrentActorContext(
            "STORE", "user", "native", "merchant", "STORE_STAFF",
            MembershipDomain.STORE, "store", "binding", 1L, 1L);

    @BeforeEach
    void setup() {
        when(memberContext.resolveWorkflowMember(actor)).thenReturn(actor);
        when(memberContext.findWorkflowWorking(actor)).thenReturn(Optional.of(new WorkingContextView(
                "working", "native", "store", "STORE", "STORE_STAFF", "role-1",
                LocalDate.now(), null, "Asia/Ho_Chi_Minh", "WORKING", 1L)));
        when(memberContext.findWorkflowActiveRoleId(actor)).thenReturn(Optional.of("role-1"));
        var role = new com.posadvance.platform.authorization.internal.entity.BusinessRoles();
        role.setRoleId("role-1");
        role.setStatus("ACTIVE");
        role.setInitialRole(false);
        role.setOwnerScope("MERCHANT");
        role.setOwnerId("merchant");
        when(roles.findById("role-1")).thenReturn(Optional.of(role));
        when(branches.findActiveMerchantBranch("merchant"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(null, "merchant", null)));
        when(permissions.findWorkflowActivePermissions(actor))
                .thenReturn(List.of(PermissionsResponse.builder().code("ROLE_ASSIGNMENT").build()));
    }

    @Test
    void onlyExactEffectivePermissionIsAccepted() {
        assertTrue(port.allowed(actor, "ROLE_ASSIGNMENT"));
        assertFalse(port.allowed(actor, "POS_OPERATION"));
    }

    @Test
    void unresolvedActorFailsClosed() {
        when(memberContext.resolveWorkflowMember(actor))
                .thenThrow(new BusinessException("NOT_AUTHORIZED", HttpStatus.FORBIDDEN));
        assertFalse(port.allowed(actor, "ROLE_ASSIGNMENT"));
    }

    @Test
    void workingRoleMismatchFailsClosed() {
        when(memberContext.findWorkflowActiveRoleId(actor)).thenReturn(Optional.of("role-foreign"));
        assertFalse(port.allowed(actor, "ROLE_ASSIGNMENT"));
    }

    @Test
    void missingActorOrPermissionDoesNotReachBackend() {
        assertFalse(port.allowed(null, "ROLE_ASSIGNMENT"));
        assertFalse(port.allowed(actor, " "));
        verifyNoInteractions(memberContext, permissions, roles, branches);
    }
}
