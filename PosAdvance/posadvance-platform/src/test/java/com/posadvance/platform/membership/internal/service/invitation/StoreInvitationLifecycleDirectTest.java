package com.posadvance.platform.membership.internal.service.invitation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.role.RoleAuditWriteApi;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.identity.NativeStoreIdentityApi;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.api.working.MemberWorkingWriteApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.internal.entity.StoreInvitation;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.invitation.InvitationRecipientRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StaffInvitationRepository;
import com.posadvance.platform.membership.internal.repository.invitation.StoreInvitationRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.merchant.api.merchant.MerchantOutboxApi;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.MerchantStoreAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.notification.api.NotificationApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.workflow.api.ApprovalApi;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * Commit 6/6: test trực tiếp vòng đời lời mời Store native
 * (acceptStore/manageStore revoke+resend/expireDueInvitations) — trước đây
 * chỉ có test policy resend và expire của Group. Mock toàn bộ cổng ngoài,
 * fence chạy thẳng body để kiểm tra transition/trạng thái thật của service.
 * Chưa chạy trong môi trường Muse (NOT_RUN).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StoreInvitationLifecycleDirectTest {
    @Mock StaffInvitationRepository staff;
    @Mock StoreInvitationRepository storeInvitations;
    @Mock InvitationRecipientRepository recipients;
    @Mock MemberContextRepository members;
    @Mock MemberWorkingContextRepository workingContexts;
    @Mock MemberWriteApi memberWriter;
    @Mock MemberWorkingWriteApi workingWriter;
    @Mock NativeStoreIdentityApi nativeIdentity;
    @Mock MemberContextApi contexts;
    @Mock RoleAuditWriteApi audit;
    @Mock InvitationIdentityProvider identities;
    @Mock NativeIdentityFenceApi identityFence;
    @Mock AuthorizationFenceApi fences;
    @Mock ScopedPermissionApi permissions;
    @Mock CurrentActorContextProvider actors;
    @Mock MerchantQueryApi merchants;
    @Mock OrganizationBranchApi branches;
    @Mock GroupQueryApi groups;
    @Mock MerchantStoreAssignmentApi bindings;
    @Mock MerchantOutboxApi identityOutbox;
    @Mock StoreQueryApi stores;
    @Mock InvitationTokens tokens;
    @Mock ApprovalApi approvals;
    @Mock InvitationApprovalVerifier verifier;
    @Mock InvitationDeliveryService delivery;
    @Mock NotificationApi notifications;
    @Mock InvitationReadService views;
    @Mock InvitationRecipientEligibilityPolicy eligibility;
    @Mock EntityManager entityManager;
    @InjectMocks InvitationLifecycleService service;

    private StoreInvitation invitation;
    private final CurrentActorContext manager = new CurrentActorContext(
            "MERCHANT", "manager-subject", "manager-1", "merchant-1", "MERCHANT_STAFF");

    @BeforeEach
    void setUp() {
        invitation = new StoreInvitation();
        invitation.setInvitationId("inv-1");
        invitation.setStoreId("store-1");
        invitation.setEmail("member@example.test");
        invitation.setTokenHash("hash-1");
        invitation.setGeneration("gen-1");
        invitation.setStatus("PENDING");
        invitation.setExpiresAt(Instant.now().plusSeconds(86400));
        invitation.setLastSentAt(Instant.now().minusSeconds(3600));
        invitation.setRoleProposal(Map.of("role-1", 1L));
        invitation.setInvitedBy("manager-1");
        invitation.setApprovalRequestId("approval-1");
        invitation.setProposalHash("proposal-hash");
        invitation.setVersion(3L);

        when(storeInvitations.findById("inv-1")).thenReturn(Optional.of(invitation));
        when(storeInvitations.lockById("inv-1")).thenReturn(Optional.of(invitation));
        when(bindings.findActiveAssignmentByStoreId("store-1"))
                .thenReturn(Optional.of(new MerchantStoreAssignmentApi.Binding(
                        "binding-1", "merchant-1", "store-1", 1L)));
        when(actors.current()).thenReturn(manager);
        when(contexts.refreshCurrentContext(manager)).thenReturn(manager);
        when(permissions.allowed(eq(manager), anyString())).thenReturn(true);
        when(identityFence.withinUsers(anyList(), any()))
                .thenAnswer(call -> ((Supplier<?>) call.getArgument(1)).get());
        when(fences.within(anyString(), anyString(), anyList(), anyList(), anyList(), any()))
                .thenAnswer(call -> ((Supplier<?>) call.getArgument(5)).get());
        when(fences.withinMany(anyString(), anyList(), anyList(), anyList(), anyList(), anyList(), any()))
                .thenAnswer(call -> ((Supplier<?>) call.getArgument(6)).get());
        when(views.storeResponse(eq(invitation), eq("merchant-1"))).thenAnswer(call ->
                new InvitationReadService.StoreInvitationResponse("inv-1", "store-1", "merchant-1",
                        invitation.getStatus(), invitation.getExpiresAt(),
                        invitation.getCanonicalRecipientId(), invitation.getVersion(), true, true,
                        LocalDate.now(), null, "Asia/Ho_Chi_Minh", invitation.getPhone(),
                        invitation.getEmail(), invitation.getFirstName(), invitation.getLastName()));
    }

    @Test
    void acceptStoreCreatesWorkingAndMarksAccepted() {
        var recipient = new AuthenticatedIdentity("member-subject", "member@example.test", true);
        when(identities.currentVerified()).thenReturn(recipient);
        when(tokens.matches("raw-token", "hash-1")).thenReturn(true);
        when(verifier.verify(invitation, "merchant-1")).thenReturn(manager);
        when(branches.findActiveMerchantBranch("merchant-1"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(null, "merchant-1", null)));
        when(members.findBySubject("member-subject")).thenReturn(Optional.empty());
        when(memberWriter.resolveVerifiedIdentity("member-subject")).thenReturn("member-1");
        when(workingWriter.joinWorking(any())).thenReturn(new WorkingContextView(
                "working-1", "member-1", "store-1", "STORE", "STAFF", "role-1",
                LocalDate.now(), null, "Asia/Ho_Chi_Minh", "WORKING", 0L));
        doAnswer(call -> {
            ((Runnable) call.getArgument(5)).run();
            return null;
        }).when(approvals).acceptApprovedInvitation(anyString(), anyString(), anyString(),
                anyString(), anyString(), any(Runnable.class));

        var response = service.acceptStore("inv-1", "raw-token");

        assertEquals("ACCEPTED", invitation.getStatus());
        assertEquals("member-1", invitation.getCanonicalRecipientId());
        assertEquals("working-1", invitation.getAcceptedWorkingId());
        assertEquals("ACCEPTED", response.status());
        verify(nativeIdentity).recompute("member-subject");
    }

    @Test
    void acceptStoreRejectsDeclinedInvitation() {
        invitation.setStatus("DECLINED");
        when(identities.currentVerified()).thenReturn(
                new AuthenticatedIdentity("member-subject", "member@example.test", true));
        when(tokens.matches("raw-token", "hash-1")).thenReturn(true);

        var ex = assertThrows(BusinessException.class, () -> service.acceptStore("inv-1", "raw-token"));
        assertEquals("INVITATION_NOT_PENDING", ex.getMessage());
    }

    @Test
    void revokeStoreOnlyPendingAndWithdrawsMail() {
        var response = service.manageStore("store-1", "inv-1", 3L, false);

        assertEquals("REVOKED", invitation.getStatus());
        assertEquals("REVOKED", response.status());
        verify(notifications).withdrawSource(NotificationApi.SourceKind.STORE_INVITATION, "inv-1");

        invitation.setStatus("ACCEPTED");
        var ex = assertThrows(BusinessException.class,
                () -> service.manageStore("store-1", "inv-1", 3L, false));
        assertEquals("INVITATION_NOT_PENDING", ex.getMessage());
    }

    @Test
    void resendStoreBlockedForDeclinedRevokedAndCooldown() {
        invitation.setStatus("DECLINED");
        var declined = assertThrows(BusinessException.class,
                () -> service.manageStore("store-1", "inv-1", 3L, true));
        assertEquals("INVITATION_REISSUE_NOT_ALLOWED", declined.getErrorCode());

        invitation.setStatus("REVOKED");
        var revoked = assertThrows(BusinessException.class,
                () -> service.manageStore("store-1", "inv-1", 3L, true));
        assertEquals("INVITATION_REISSUE_NOT_ALLOWED", revoked.getErrorCode());

        invitation.setStatus("PENDING");
        invitation.setLastSentAt(Instant.now().minusSeconds(60));
        var cooldown = assertThrows(BusinessException.class,
                () -> service.manageStore("store-1", "inv-1", 3L, true));
        assertEquals("INVITATION_RESEND_COOLDOWN", cooldown.getErrorCode());
    }

    @Test
    void resendStoreAfterCooldownRotatesGeneration() {
        when(tokens.configured()).thenReturn(true);
        when(tokens.deliveryToken(eq("inv-1"), anyString())).thenReturn("new-raw");
        when(tokens.hash("new-raw")).thenReturn("hash-2");

        service.manageStore("store-1", "inv-1", 3L, true);

        assertEquals("PENDING", invitation.getStatus());
        assertEquals("hash-2", invitation.getTokenHash());
        verify(delivery).enqueueApprovedInvitation("STORE_INVITATION", "inv-1");
    }

    @Test
    void expireStoreTransitionsOnlyOverduePending() {
        invitation.setExpiresAt(Instant.now().minusSeconds(60));
        when(staff.findDueExpiryIds(any(), any(), any())).thenReturn(List.of());
        when(storeInvitations.findDueExpiryIds(eq("PENDING"), any(), any()))
                .thenReturn(List.of("inv-1"));

        service.expireDueInvitations();

        assertEquals("EXPIRED", invitation.getStatus());
        verify(notifications).withdrawSource(NotificationApi.SourceKind.STORE_INVITATION, "inv-1");
    }
}
