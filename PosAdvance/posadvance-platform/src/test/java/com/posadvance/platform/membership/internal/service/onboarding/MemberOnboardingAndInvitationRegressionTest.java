package com.posadvance.platform.membership.internal.service.onboarding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.membership.api.dto.MembershipDto;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.membership.internal.dto.session.MerchantSessionResponse.PendingInvitation;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.invitation.InvitationQueryRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Kiểm thử hồi quy các trạng thái Group-first onboarding và pending invitations sau V5_62 (HIST-P0-001):
 * - User chưa có Group & không có lời mời -> SETUP_AVAILABLE
 * - User chưa có Group & có lời mời đang chờ -> INVITATION_PENDING
 * - User có Group nhưng chưa có Merchant -> GROUP_WORKSPACE_READY (hasMerchant=false)
 * - User có Group và có Merchant -> GROUP_WORKSPACE_READY (hasMerchant=true)
 * - User có Merchant/Store -> WORKSPACE_READY
 */
class MemberOnboardingAndInvitationRegressionTest {

    private MemberQueryApi members;
    private MemberContextApi contexts;
    private InvitationQueryRepository invitations;
    private MerchantQueryApi merchants;
    private BusinessRoleQueryApi roles;
    private MemberContextRepository memberContexts;
    private InvitationIdentityProvider identities;
    private MemberWorkingContextRepository workings;
    private GroupQueryApi groups;
    private OrganizationBranchApi branches;
    private PermissionQueryApi permissions;
    private AuthorizationApi authorization;
    private MemberOnboardingService service;

    @BeforeEach
    void setUp() {
        members = mock(MemberQueryApi.class);
        contexts = mock(MemberContextApi.class);
        invitations = mock(InvitationQueryRepository.class);
        merchants = mock(MerchantQueryApi.class);
        roles = mock(BusinessRoleQueryApi.class);
        memberContexts = mock(MemberContextRepository.class);
        identities = mock(InvitationIdentityProvider.class);
        workings = mock(MemberWorkingContextRepository.class);
        groups = mock(GroupQueryApi.class);
        branches = mock(OrganizationBranchApi.class);
        permissions = mock(PermissionQueryApi.class);
        authorization = mock(AuthorizationApi.class);

        service = new MemberOnboardingService(
                members, contexts, invitations, merchants, roles, memberContexts,
                identities, workings, groups, branches, permissions, authorization,
                mock(com.posadvance.platform.membership.internal.accountstatus.SuspensionExpiryService.class));

        Jwt jwt = new Jwt("token-value", Instant.now().minusSeconds(60), Instant.now().plusSeconds(300),
                Map.of("alg", "RS256"),
                Map.of("iss", "http://localhost:8088/realms/BanHangSo",
                        "sub", "sub-user-1", "email", "qa-user@example.test", "email_verified", true, "name", "QA User"));
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        when(identities.currentVerified()).thenReturn(new AuthenticatedIdentity("sub-user-1", "qa-user@example.test", true));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void userWithoutGroupAndWithoutInvitationsGetsSetupAvailable() {
        when(members.findBySubject("sub-user-1")).thenReturn(Optional.empty());
        when(invitations.findPendingForVerifiedEmail("qa-user@example.test", null)).thenReturn(List.of());

        var session = service.currentSession();
        assertEquals("SETUP_AVAILABLE", session.getSessionStatus());
        assertFalse(session.isHasMerchant());
        assertTrue(session.getWorkspaces().isEmpty());
        assertTrue(session.getInvitations().isEmpty());
    }

    @Test
    void userWithoutGroupWithPendingInvitationGetsInvitationPending() {
        var invite = new PendingInvitation("inv-1", "MERCHANT", "merchant-a", Instant.now().plusSeconds(3600));
        when(members.findBySubject("sub-user-1")).thenReturn(Optional.empty());
        when(invitations.findPendingForVerifiedEmail("qa-user@example.test", null)).thenReturn(List.of(invite));

        var session = service.currentSession();
        assertEquals("INVITATION_PENDING", session.getSessionStatus());
        assertFalse(session.isHasMerchant());
        assertEquals(1, session.getInvitations().size());
        assertEquals("inv-1", session.getInvitations().getFirst().invitationId());
    }

    @Test
    void userWithGroupButWithoutMerchantGetsGroupWorkspaceReadyWithHasMerchantFalse() {
        var member = mock(MembershipDto.class);
        when(member.membershipId()).thenReturn("mem-1");
        when(member.status()).thenReturn("ACTIVE");
        var working = mock(MemberWorkingContext.class);
        when(working.getWorkingStatus()).thenReturn("WORKING");
        when(working.getWorkingScope()).thenReturn("GROUP");

        var actor = mock(CurrentActorContext.class);
        when(actor.subject()).thenReturn("sub-user-1");
        when(actor.membershipId()).thenReturn("mem-1");
        when(actor.membershipType()).thenReturn("GROUP_OWNER");
        when(actor.membershipScope()).thenReturn("GROUP");
        when(actor.membershipDomain()).thenReturn(MembershipDomain.GROUP);
        when(actor.groupId()).thenReturn("grp-1");
        var perm = mock(com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.class);
        when(perm.getCode()).thenReturn("GROUP_OVERVIEW");
        var group = mock(GroupSummary.class);
        when(group.status()).thenReturn("ACTIVE");
        when(group.groupId()).thenReturn("grp-1");
        when(group.name()).thenReturn("QA Group");
        var decision = mock(AuthorizationDecisionDto.class);
        when(decision.isAllowed()).thenReturn(true);
        when(decision.membershipId()).thenReturn("mem-1");

        when(members.findBySubject("sub-user-1")).thenReturn(Optional.of(member));
        when(invitations.findPendingForVerifiedEmail("qa-user@example.test", "mem-1")).thenReturn(List.of());
        when(workings.findByMemberIdAndWorkingStatusIn("mem-1", List.of("PENDING", "WORKING"))).thenReturn(List.of(working));
        when(contexts.initMemberContext()).thenReturn(actor);
        when(groups.findById("grp-1")).thenReturn(Optional.of(group));
        when(permissions.findOwnActivePermissions(actor)).thenReturn(List.of(perm));
        when(authorization.author(eq("GROUP_OVERVIEW"), eq("GROUP"), eq("grp-1"), eq(null), eq("sub-user-1")))
                .thenReturn(decision);
        when(branches.findActiveMerchantIdsInGroup("grp-1")).thenReturn(List.of());

        var session = service.currentSession();
        assertEquals("GROUP_WORKSPACE_READY", session.getSessionStatus());
        assertEquals("grp-1", session.getGroupId());
        assertEquals("QA Group", session.getGroupName());
        assertEquals("GROUP", session.getWorkspaceScope());
        assertFalse(session.isHasMerchant());
        assertTrue(session.getWorkspaces().isEmpty());
    }

    @Test
    void userWithGroupAndActiveMerchantGetsGroupWorkspaceReadyWithHasMerchantTrue() {
        var member = mock(MembershipDto.class);
        when(member.membershipId()).thenReturn("mem-1");
        when(member.status()).thenReturn("ACTIVE");
        var working = mock(MemberWorkingContext.class);
        when(working.getWorkingStatus()).thenReturn("WORKING");
        when(working.getWorkingScope()).thenReturn("GROUP");

        var actor = mock(CurrentActorContext.class);
        when(actor.subject()).thenReturn("sub-user-1");
        when(actor.membershipId()).thenReturn("mem-1");
        when(actor.membershipType()).thenReturn("GROUP_OWNER");
        when(actor.membershipScope()).thenReturn("GROUP");
        when(actor.membershipDomain()).thenReturn(MembershipDomain.GROUP);
        when(actor.groupId()).thenReturn("grp-1");
        var perm = mock(com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse.class);
        when(perm.getCode()).thenReturn("GROUP_OVERVIEW");
        var group = mock(GroupSummary.class);
        when(group.status()).thenReturn("ACTIVE");
        when(group.groupId()).thenReturn("grp-1");
        when(group.name()).thenReturn("QA Group");
        var decision = mock(AuthorizationDecisionDto.class);
        when(decision.isAllowed()).thenReturn(true);
        when(decision.membershipId()).thenReturn("mem-1");
        var merchantDto = mock(MerchantSummaryDto.class);
        when(merchantDto.isActive()).thenReturn(true);
        when(merchantDto.merchantId()).thenReturn("merchant-grp-1");
        when(merchantDto.displayName()).thenReturn("Group Merchant A");

        when(members.findBySubject("sub-user-1")).thenReturn(Optional.of(member));
        when(invitations.findPendingForVerifiedEmail("qa-user@example.test", "mem-1")).thenReturn(List.of());
        when(workings.findByMemberIdAndWorkingStatusIn("mem-1", List.of("PENDING", "WORKING"))).thenReturn(List.of(working));
        when(contexts.initMemberContext()).thenReturn(actor);
        when(groups.findById("grp-1")).thenReturn(Optional.of(group));
        when(permissions.findOwnActivePermissions(actor)).thenReturn(List.of(perm));
        when(authorization.author(eq("GROUP_OVERVIEW"), eq("GROUP"), eq("grp-1"), eq(null), eq("sub-user-1")))
                .thenReturn(decision);
        when(branches.findActiveMerchantIdsInGroup("grp-1")).thenReturn(List.of("merchant-grp-1"));
        when(merchants.findById("merchant-grp-1")).thenReturn(Optional.of(merchantDto));

        var session = service.currentSession();
        assertEquals("GROUP_WORKSPACE_READY", session.getSessionStatus());
        assertTrue(session.isHasMerchant());
        assertEquals(1, session.getWorkspaces().size());
        assertEquals("merchant-grp-1", session.getWorkspaces().getFirst().merchantId());
    }

    @Test
    void userWithMerchantOrStoreGetsWorkspaceReadyAndPreservesPendingInvitations() {
        var member = mock(MembershipDto.class);
        when(member.membershipId()).thenReturn("mem-2");
        when(member.status()).thenReturn("ACTIVE");
        var working = mock(MemberWorkingContext.class);
        when(working.getWorkingStatus()).thenReturn("WORKING");
        when(working.getWorkingScope()).thenReturn("STORE");

        var actor = mock(CurrentActorContext.class);
        when(actor.subject()).thenReturn("sub-user-1");
        when(actor.membershipId()).thenReturn("mem-2");
        when(actor.membershipType()).thenReturn("STORE_STAFF");
        when(actor.membershipScope()).thenReturn("STORE");
        when(actor.membershipDomain()).thenReturn(MembershipDomain.STORE);
        when(actor.merchantId()).thenReturn("merchant-1");
        when(actor.storeId()).thenReturn("store-1");
        var verifiedWork = mock(WorkingContextView.class);
        when(verifiedWork.roleId()).thenReturn("role-1");
        var merchantDto = mock(MerchantSummaryDto.class);
        when(merchantDto.isActive()).thenReturn(true);
        when(merchantDto.merchantId()).thenReturn("merchant-1");
        when(merchantDto.displayName()).thenReturn("Merchant One");
        var pending = List.of(new PendingInvitation("inv-store-2", "STORE", "store-2", Instant.now().plusSeconds(3600)));

        when(members.findBySubject("sub-user-1")).thenReturn(Optional.of(member));
        when(invitations.findPendingForVerifiedEmail("qa-user@example.test", "mem-2")).thenReturn(pending);
        when(workings.findByMemberIdAndWorkingStatusIn("mem-2", List.of("PENDING", "WORKING"))).thenReturn(List.of(working));
        when(contexts.initMemberContext()).thenReturn(actor);
        when(contexts.findCurrentWorking(actor)).thenReturn(Optional.of(verifiedWork));
        when(roles.hasActiveRole(actor)).thenReturn(true);
        when(contexts.findOwnActiveRoleId(actor)).thenReturn(Optional.of("role-1"));
        when(roles.isUsableForNativeStore("role-1", "merchant-1")).thenReturn(true);
        when(merchants.findById("merchant-1")).thenReturn(Optional.of(merchantDto));

        var session = service.currentSession();
        assertEquals("WORKSPACE_READY", session.getSessionStatus());
        assertTrue(session.isHasMerchant());
        assertEquals("merchant-1", session.getActiveMerchantId());
        assertEquals(1, session.getWorkspaces().size());
        assertEquals(1, session.getInvitations().size());
    }
}
